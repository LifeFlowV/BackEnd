package br.com.lifeflow.category;

import br.com.lifeflow.category.dto.CategoryRequest;
import br.com.lifeflow.category.dto.CategoryResponse;
import br.com.lifeflow.common.exception.BusinessRuleException;
import br.com.lifeflow.common.exception.ConflictException;
import br.com.lifeflow.common.exception.NotFoundException;
import br.com.lifeflow.card.CardPurchaseRepository;
import br.com.lifeflow.debt.DebtRepository;
import br.com.lifeflow.event.EventRepository;
import br.com.lifeflow.recurring.RecurringTemplateRepository;
import br.com.lifeflow.task.TaskRepository;
import br.com.lifeflow.transaction.FinancialTransactionRepository;
import java.text.Collator;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Regras: no máximo 2 níveis; subcategoria herda o tipo do pai; nome único entre irmãos;
 * desativar a categoria principal desativa as subcategorias; não há troca de pai.
 */
@Service
public class CategoryService {

    private static final UUID NIL = new UUID(0L, 0L);
    private static final Collator PT_BR = Collator.getInstance(Locale.forLanguageTag("pt-BR"));
    private static final Comparator<Category> BY_NAME = Comparator.comparing(Category::getName, PT_BR);

    private final CategoryRepository categories;
    private final FinancialTransactionRepository transactions;
    private final CardPurchaseRepository purchases;
    private final DebtRepository debts;
    private final TaskRepository taskRepository;
    private final EventRepository eventRepository;
    private final RecurringTemplateRepository templateRepository;

    public CategoryService(CategoryRepository categories, FinancialTransactionRepository transactions, CardPurchaseRepository purchases,
                           DebtRepository debts, TaskRepository taskRepository, EventRepository eventRepository,
                           RecurringTemplateRepository templateRepository) {
        this.taskRepository = taskRepository;
        this.eventRepository = eventRepository;
        this.templateRepository = templateRepository;
        this.categories = categories;
        this.transactions = transactions;
        this.purchases = purchases;
        this.debts = debts;
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> tree(UUID userId, boolean includeInactive) {
        List<Category> all = categories.findByUserId(userId).stream().sorted(BY_NAME).toList();
        Map<UUID, List<Category>> childrenByParent = all.stream()
                .filter(c -> c.getParentId() != null)
                .collect(Collectors.groupingBy(Category::getParentId));
        return all.stream()
                .filter(c -> c.getParentId() == null)
                .filter(c -> includeInactive || c.isActive())
                .map(c -> CategoryResponse.of(c, childrenByParent.getOrDefault(c.getId(), List.of()).stream()
                        .filter(k -> includeInactive || k.isActive())
                        .map(CategoryResponse::leaf).toList()))
                .toList();
    }

    @Transactional(readOnly = true)
    public CategoryResponse get(UUID userId, UUID id) {
        Category category = find(userId, id);
        List<CategoryResponse> kids = categories.findByUserIdAndParentId(userId, id).stream()
                .sorted(BY_NAME).map(CategoryResponse::leaf).toList();
        return CategoryResponse.of(category, kids);
    }

    @Transactional
    public CategoryResponse create(UUID userId, CategoryRequest request) {
        String name = request.name().trim();
        CategoryType type;
        if (request.parentId() != null) {
            Category parent = find(userId, request.parentId());
            if (parent.getParentId() != null) {
                throw new BusinessRuleException("Subcategorias não podem ter outras subcategorias.", "parentId");
            }
            if (!parent.isActive()) {
                throw new BusinessRuleException("Não é possível criar subcategoria em uma categoria inativa.", "parentId");
            }
            type = parent.getType();
        } else {
            if (request.type() == null) {
                throw new BusinessRuleException("Informe o tipo da categoria.", "type");
            }
            type = request.type();
        }
        assertNameFree(userId, request.parentId(), name, NIL);
        Category saved = categories.saveAndFlush(new Category(userId, request.parentId(), name,
                clean(request.description()), type, request.color(), request.icon()));
        return CategoryResponse.leaf(saved);
    }

    @Transactional
    public CategoryResponse update(UUID userId, UUID id, CategoryRequest request) {
        Category category = find(userId, id);
        String name = request.name().trim();
        assertNameFree(userId, category.getParentId(), name, id);

        CategoryType newType = request.type();
        if (newType != null && newType != category.getType()) {
            if (category.getParentId() != null) {
                throw new BusinessRuleException("A subcategoria usa o tipo da categoria principal.", "type");
            }
            category.setType(newType);
            categories.findByUserIdAndParentId(userId, id).forEach(child -> child.setType(newType));
        }
        category.update(name, clean(request.description()), request.color(), request.icon());
        return get(userId, categories.saveAndFlush(category).getId());
    }

    @Transactional
    public CategoryResponse setActive(UUID userId, UUID id, boolean active) {
        Category category = find(userId, id);
        if (active && category.getParentId() != null) {
            Category parent = find(userId, category.getParentId());
            if (!parent.isActive()) {
                throw new BusinessRuleException("Reative primeiro a categoria principal.");
            }
        }
        category.setActive(active);
        if (!active) {
            categories.findByUserIdAndParentId(userId, id).forEach(child -> child.setActive(false));
        }
        categories.flush();
        return get(userId, id);
    }

    /** Exclusão só sem subcategorias e sem uso em transações; categorias em uso devem ser desativadas. */
    @Transactional
    public void delete(UUID userId, UUID id) {
        Category category = find(userId, id);
        if (!categories.findByUserIdAndParentId(userId, id).isEmpty()) {
            throw new BusinessRuleException("Exclua as subcategorias antes de excluir a categoria principal.");
        }
        if (transactions.existsByUserIdAndCategoryIdIn(userId, List.of(id))
                || purchases.existsByUserIdAndCategoryIdIn(userId, List.of(id))
                || debts.existsByUserIdAndCategoryIdIn(userId, List.of(id))
                || taskRepository.existsByUserIdAndCategoryIdIn(userId, List.of(id))
                || eventRepository.existsByUserIdAndCategoryIdIn(userId, List.of(id))
                || templateRepository.existsByUserIdAndCategoryIdIn(userId, List.of(id))) {
            throw new BusinessRuleException("Esta categoria já foi usada em lançamentos. Desative-a em vez de excluir.");
        }
        categories.delete(category);
    }

    /** Idempotente: cria apenas as categorias padrão que ainda não existem (por nome e pai). Retorna quantas criou. */
    @Transactional
    public int restoreDefaults(UUID userId) {
        int created = 0;
        for (DefaultCategories.Group group : DefaultCategories.ALL) {
            Category parent = categories.findByUserIdAndParentIdIsNullAndNameIgnoreCase(userId, group.name()).orElse(null);
            if (parent == null) {
                parent = categories.saveAndFlush(new Category(userId, null, group.name(), null, group.type(), group.color(), group.icon()));
                created++;
            }
            for (String childName : group.children()) {
                if (!categories.existsByUserIdAndParentIdAndNameIgnoreCase(userId, parent.getId(), childName)) {
                    categories.save(new Category(userId, parent.getId(), childName, null, parent.getType(), null, null));
                    created++;
                }
            }
        }
        categories.flush();
        return created;
    }

    private Category find(UUID userId, UUID id) {
        return categories.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Categoria não encontrada."));
    }

    private void assertNameFree(UUID userId, UUID parentId, String name, UUID excludeId) {
        boolean taken = parentId == null
                ? categories.existsByUserIdAndParentIdIsNullAndNameIgnoreCaseAndIdNot(userId, name, excludeId)
                : categories.existsByUserIdAndParentIdAndNameIgnoreCaseAndIdNot(userId, parentId, name, excludeId);
        if (taken) {
            throw new ConflictException("Já existe uma categoria com este nome neste nível.", "name");
        }
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
