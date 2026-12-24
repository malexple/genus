package ru.mcs.genus.search;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Repository
public class SearchRepository {

    private final JdbcClient jdbc;

    public SearchRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Персоны из списка кандидатов, у которых каждый токен встречается в одной из строк имени,
     * а при заданном диапазоне есть факт рождения с датой в диапазоне [birthFrom, birthTo).
     */
    public List<UUID> matches(int orgId, List<UUID> candidates, List<String> tokens, OffsetDateTime birthFrom,
                              OffsetDateTime birthTo, int limit) {
        StringBuilder sql = new StringBuilder("SELECT t.person_guid FROM (SELECT person_guid, "
                + "string_agg(s, ' ') AS txt FROM person_name_text "
                + "WHERE org_id = :o AND person_guid IN (:ids) GROUP BY person_guid) t WHERE TRUE");
        for (int i = 0; i < tokens.size(); i++) {
            sql.append(" AND t.txt LIKE :t").append(i).append(" ESCAPE '\\'");
        }
        if (birthFrom != null || birthTo != null) {
            sql.append(" AND EXISTS (SELECT 1 FROM person_fact_index f WHERE f.org_id = :o "
                    + "AND f.person_guid = t.person_guid AND f.ftype = 'birth'");
            if (birthFrom != null) {
                sql.append(" AND f.fdate >= :bf");
            }
            if (birthTo != null) {
                sql.append(" AND f.fdate < :bt");
            }
            sql.append(")");
        }
        sql.append(" LIMIT :lim");
        JdbcClient.StatementSpec spec = jdbc.sql(sql.toString())
                .param("o", orgId)
                .param("ids", candidates)
                .param("lim", limit);
        for (int i = 0; i < tokens.size(); i++) {
            spec = spec.param("t" + i, "%" + escapeLike(tokens.get(i)) + "%");
        }
        if (birthFrom != null) {
            spec = spec.param("bf", birthFrom, Types.TIMESTAMP_WITH_TIMEZONE);
        }
        if (birthTo != null) {
            spec = spec.param("bt", birthTo, Types.TIMESTAMP_WITH_TIMEZONE);
        }
        return spec.query(UUID.class).list();
    }

    public Map<UUID, OffsetDateTime> birthDates(int orgId, List<UUID> persons) {
        Map<UUID, OffsetDateTime> result = new HashMap<>();
        if (persons.isEmpty()) {
            return result;
        }
        jdbc.sql("SELECT person_guid, min(fdate) AS d FROM person_fact_index WHERE org_id = :o "
                        + "AND ftype = 'birth' AND fdate IS NOT NULL AND person_guid IN (:ids) GROUP BY person_guid")
                .param("o", orgId)
                .param("ids", persons)
                .query((rs, i) -> {
                    result.put(rs.getObject("person_guid", UUID.class), rs.getObject("d", OffsetDateTime.class));
                    return 0;
                })
                .list();
        return result;
    }

    static String escapeLike(String token) {
        return token.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
