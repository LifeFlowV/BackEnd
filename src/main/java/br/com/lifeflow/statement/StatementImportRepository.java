package br.com.lifeflow.statement;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/** Histórico das importações. SQL direto: são só inclusões, leituras e a remoção ao desfazer. */
@Repository
public class StatementImportRepository {

    record Batch(UUID id, UUID accountId, String accountName, int created, int settled, Instant createdAt) { }

    record Item(UUID transactionId, boolean settledPlanned, long version) { }

    private static final String SELECT = "SELECT i.id, i.account_id, a.name, i.created_count, i.settled_count, i.created_at "
            + "FROM statement_import i JOIN account a ON a.id = i.account_id WHERE i.user_id = ? ";

    private static final RowMapper<Batch> BATCH = (rs, n) -> new Batch(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
            rs.getString(3), rs.getInt(4), rs.getInt(5), rs.getTimestamp(6).toInstant());

    private final JdbcTemplate jdbc;

    public StatementImportRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    UUID create(UUID userId, UUID accountId, int created, int settled, List<Item> items) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO statement_import (id, user_id, account_id, created_count, settled_count) VALUES (?, ?, ?, ?, ?)",
                id, userId, accountId, created, settled);
        jdbc.batchUpdate("INSERT INTO statement_import_item (import_id, transaction_id, settled_planned, transaction_version) VALUES (?, ?, ?, ?)",
                items.stream().map(item -> new Object[] {id, item.transactionId(), item.settledPlanned(), item.version()}).toList());
        return id;
    }

    List<Batch> recent(UUID userId, int limit) {
        return jdbc.query(SELECT + "ORDER BY i.created_at DESC LIMIT ?", BATCH, userId, limit);
    }

    Optional<Batch> find(UUID userId, UUID id) {
        return jdbc.query(SELECT + "AND i.id = ?", BATCH, userId, id).stream().findFirst();
    }

    /** Bloqueia a importação enquanto é desfeita: dois pedidos simultâneos não mexem nas mesmas transações. */
    boolean lock(UUID userId, UUID id) {
        return !jdbc.queryForList("SELECT id FROM statement_import WHERE id = ? AND user_id = ? FOR UPDATE", id, userId).isEmpty();
    }

    List<Item> items(UUID importId) {
        return jdbc.query("SELECT transaction_id, settled_planned, transaction_version FROM statement_import_item WHERE import_id = ?",
                (rs, n) -> new Item(rs.getObject(1, UUID.class), rs.getBoolean(2), rs.getLong(3)), importId);
    }

    void delete(UUID id) {
        jdbc.update("DELETE FROM statement_import WHERE id = ?", id);
    }
}
