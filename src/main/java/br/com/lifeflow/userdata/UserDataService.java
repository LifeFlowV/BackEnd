package br.com.lifeflow.userdata;

import br.com.lifeflow.common.exception.BusinessRuleException;
import br.com.lifeflow.user.User;
import br.com.lifeflow.user.UserRepository;
import com.fasterxml.jackson.databind.util.RawValue;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cópia e exclusão dos dados de uma pessoa (LGPD). As tabelas são descobertas no próprio banco (toda tabela com
 * {@code user_id}), então uma tabela criada depois entra na cópia e na exclusão sem mudar este código.
 */
@Service
public class UserDataService {

    /**
     * Segredos, não dados da pessoa: hashes de links de recuperação de senha e o token de acesso ao Google. Apagados
     * junto, mas fora da cópia.
     */
    private static final Set<String> NOT_EXPORTED = Set.of("password_reset_token", "google_connection");

    /** Tabelas de ligação não têm user_id: saem na cópia pela etiqueta e são apagadas em cascata. */
    private static final List<String> TAG_LINKS = List.of("event_tag", "task_tag", "transaction_tag");

    private final JdbcTemplate jdbc;
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final Clock clock;

    public UserDataService(JdbcTemplate jdbc, UserRepository users, PasswordEncoder passwords, Clock clock) {
        this.jdbc = jdbc;
        this.users = users;
        this.passwords = passwords;
        this.clock = clock;
    }

    public record Profile(String name, String email, String timezone) { }

    public record Export(int format, Instant exportedAt, Profile user, Map<String, RawValue> data) { }

    @Transactional(readOnly = true)
    public Export export(UUID userId) {
        User user = users.findById(userId).orElseThrow();
        Map<String, RawValue> data = new TreeMap<>();
        for (String table : userTables()) {
            if (!NOT_EXPORTED.contains(table)) data.put(table, rows("select * from " + table + " where user_id = ?", userId));
        }
        for (String link : TAG_LINKS) {
            data.put(link, rows("select l.* from " + link + " l join tag g on g.id = l.tag_id where g.user_id = ?", userId));
        }
        return new Export(1, Instant.now(clock), new Profile(user.getName(), user.getEmail(), user.getTimezone()), data);
    }

    /** Apaga a conta e tudo o que é dela. Não tem volta. Devolve o e-mail, para encerrar as sessões. */
    @Transactional
    public String delete(UUID userId, String password) {
        User user = users.findById(userId).orElseThrow();
        if (!passwords.matches(password, user.getPasswordHash())) {
            throw new BusinessRuleException("Senha incorreta.", "password");
        }
        // Segura a conta: um lançamento feito em outra aba espera aqui e depois falha, em vez de sobrar sem dono.
        jdbc.queryForList("select id from app_user where id = ? for update", userId);
        for (String table : deletionOrder(userTables())) {
            // categoria principal não pode sair antes das filhas (ON DELETE RESTRICT)
            if (table.equals("category")) jdbc.update("delete from category where user_id = ? and parent_id is not null", userId);
            jdbc.update("delete from " + table + " where user_id = ?", userId);
        }
        jdbc.update("delete from app_user where id = ?", userId);
        return user.getEmail();
    }

    private RawValue rows(String query, UUID userId) {
        return new RawValue(jdbc.queryForObject("select cast(coalesce(json_agg(q), '[]') as text) from (" + query + ") q", String.class, userId));
    }

    private List<String> userTables() {
        return jdbc.queryForList("select c.table_name from information_schema.columns c "
                + "join information_schema.tables t on t.table_schema = c.table_schema and t.table_name = c.table_name "
                + "where c.table_schema = current_schema() and c.column_name = 'user_id' and t.table_type = 'BASE TABLE' "
                + "order by c.table_name", String.class);
    }

    /** Quem referencia é apagado antes de quem é referenciado, conforme as chaves estrangeiras do banco. */
    private List<String> deletionOrder(List<String> tables) {
        Map<String, Set<String>> referencedBy = new HashMap<>();
        jdbc.query("select child.relname as child, parent.relname as parent from pg_constraint k "
                + "join pg_class child on child.oid = k.conrelid join pg_class parent on parent.oid = k.confrelid "
                + "where k.contype = 'f' and child.relnamespace = cast(current_schema() as regnamespace)", row -> {
            String child = row.getString("child");
            String parent = row.getString("parent");
            if (!child.equals(parent)) referencedBy.computeIfAbsent(parent, p -> new HashSet<>()).add(child);
        });
        List<String> pending = new ArrayList<>(tables);
        List<String> order = new ArrayList<>();
        while (!pending.isEmpty()) {
            List<String> free = pending.stream()
                    .filter(t -> referencedBy.getOrDefault(t, Set.of()).stream().noneMatch(pending::contains)).toList();
            if (free.isEmpty()) throw new IllegalStateException("Referências circulares entre " + pending);
            order.addAll(free);
            pending.removeAll(free);
        }
        return order;
    }
}
