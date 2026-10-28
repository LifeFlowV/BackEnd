package br.com.lifeflow.budget;

import br.com.lifeflow.budget.MonthlyBudgetRepository.CategorySpend;
import br.com.lifeflow.budget.dto.MonthlyBudgetDtos.BudgetRequest;
import br.com.lifeflow.budget.dto.MonthlyBudgetDtos.BudgetResponse;
import br.com.lifeflow.category.Category;
import br.com.lifeflow.category.CategoryRepository;
import br.com.lifeflow.category.CategoryType;
import br.com.lifeflow.common.exception.BusinessRuleException;
import br.com.lifeflow.common.exception.NotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MonthlyBudgetService {
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);
    private final MonthlyBudgetRepository budgets;
    private final CategoryRepository categories;

    public MonthlyBudgetService(MonthlyBudgetRepository budgets, CategoryRepository categories) {
        this.budgets = budgets;
        this.categories = categories;
    }

    @Transactional(readOnly = true)
    public List<BudgetResponse> list(UUID userId, String month) {
        YearMonth period = parseMonth(month);
        Map<UUID, Category> categoryById = categories.findByUserId(userId).stream()
                .collect(java.util.stream.Collectors.toMap(Category::getId, c -> c));
        Map<UUID, BigDecimal> spending = spendingByCategory(userId, period);
        return budgets.findByUserIdAndMonth(userId, period.toString()).stream()
                .sorted(Comparator.comparing(b -> categoryName(categoryById.get(b.getCategoryId()))))
                .map(b -> response(b, categoryById.get(b.getCategoryId()), categoryById, spending))
                .toList();
    }

    @Transactional
    public BudgetResponse save(UUID userId, BudgetRequest request) {
        YearMonth period = parseMonth(request.month());
        Category category = categories.findByIdAndUserId(request.categoryId(), userId)
                .orElseThrow(() -> new NotFoundException("Categoria não encontrada."));
        if (!category.isActive()) throw new BusinessRuleException("Ative a categoria antes de criar um orçamento.", "categoryId");
        if (category.getType() == CategoryType.INCOME) {
            throw new BusinessRuleException("Orçamentos só podem ser criados para categorias de despesas.", "categoryId");
        }
        MonthlyBudget budget = budgets.findByUserIdAndMonthAndCategoryId(userId, period.toString(), category.getId())
                .orElseGet(() -> new MonthlyBudget(userId, category.getId(), period.toString(), request.limitAmount()));
        budget.setLimitAmount(request.limitAmount());
        MonthlyBudget saved = budgets.saveAndFlush(budget);
        Map<UUID, Category> categoryById = categories.findByUserId(userId).stream()
                .collect(java.util.stream.Collectors.toMap(Category::getId, c -> c));
        return response(saved, category, categoryById, spendingByCategory(userId, period));
    }

    @Transactional
    public void delete(UUID userId, UUID id) {
        MonthlyBudget budget = budgets.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new NotFoundException("Orçamento não encontrado."));
        budgets.delete(budget);
    }

    private Map<UUID, BigDecimal> spendingByCategory(UUID userId, YearMonth period) {
        String from = period.atDay(1).toString();
        String to = period.plusMonths(1).atDay(1).toString();
        Map<UUID, BigDecimal> spending = new HashMap<>();
        add(spending, budgets.settledExpenses(userId, from, to));
        add(spending, budgets.cardExpenses(userId, from, to));
        return spending;
    }

    private static void add(Map<UUID, BigDecimal> target, List<CategorySpend> rows) {
        for (CategorySpend row : rows) target.merge(row.getCategoryId(), row.getAmount(), BigDecimal::add);
    }

    private static BudgetResponse response(MonthlyBudget budget, Category category, Map<UUID, Category> categories,
                                           Map<UUID, BigDecimal> spending) {
        Set<UUID> included = new HashSet<>();
        included.add(category.getId());
        categories.values().stream().filter(c -> Objects.equals(c.getParentId(), category.getId()))
                .map(Category::getId).forEach(included::add);
        BigDecimal spent = included.stream().map(id -> spending.getOrDefault(id, ZERO)).reduce(ZERO, BigDecimal::add);
        BigDecimal limit = budget.getLimitAmount();
        BigDecimal pct = spent.multiply(BigDecimal.valueOf(100)).divide(limit, 1, RoundingMode.HALF_UP);
        String status = spent.compareTo(limit) >= 0 ? "EXCEEDED"
                : spent.multiply(BigDecimal.valueOf(100)).compareTo(limit.multiply(BigDecimal.valueOf(80))) >= 0 ? "WARNING" : "OK";
        return new BudgetResponse(budget.getId(), category.getId(), categoryName(category), budget.getMonth(), limit,
                spent, limit.subtract(spent), pct, status);
    }

    private static String categoryName(Category category) { return category == null ? "" : category.getName(); }

    private static YearMonth parseMonth(String month) {
        try { return YearMonth.parse(month); }
        catch (RuntimeException ex) { throw new BusinessRuleException("Informe um mês válido no formato AAAA-MM.", "month"); }
    }
}
