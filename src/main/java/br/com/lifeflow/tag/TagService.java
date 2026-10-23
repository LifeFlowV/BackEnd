package br.com.lifeflow.tag;

import br.com.lifeflow.common.exception.ConflictException;
import br.com.lifeflow.common.exception.NotFoundException;
import br.com.lifeflow.tag.dto.TagRequest;
import br.com.lifeflow.tag.dto.TagResponse;
import java.text.Collator;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TagService {

    private static final UUID NIL = new UUID(0L, 0L);
    private static final Collator PT_BR = Collator.getInstance(Locale.forLanguageTag("pt-BR"));

    private final TagRepository tags;

    public TagService(TagRepository tags) {
        this.tags = tags;
    }

    @Transactional(readOnly = true)
    public List<TagResponse> list(UUID userId) {
        return tags.findByUserId(userId).stream()
                .sorted(Comparator.comparing(Tag::getName, PT_BR))
                .map(TagResponse::from).toList();
    }

    @Transactional
    public TagResponse create(UUID userId, TagRequest request) {
        String name = request.name().trim();
        assertNameFree(userId, name, NIL);
        return TagResponse.from(tags.saveAndFlush(new Tag(userId, name, request.color())));
    }

    @Transactional
    public TagResponse update(UUID userId, UUID id, TagRequest request) {
        Tag tag = find(userId, id);
        String name = request.name().trim();
        assertNameFree(userId, name, id);
        tag.update(name, request.color());
        return TagResponse.from(tags.saveAndFlush(tag));
    }

    @Transactional
    public void delete(UUID userId, UUID id) {
        tags.delete(find(userId, id));
    }

    private Tag find(UUID userId, UUID id) {
        return tags.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Etiqueta não encontrada."));
    }

    private void assertNameFree(UUID userId, String name, UUID excludeId) {
        if (tags.existsByUserIdAndNameIgnoreCaseAndIdNot(userId, name, excludeId)) {
            throw new ConflictException("Já existe uma etiqueta com este nome.", "name");
        }
    }
}
