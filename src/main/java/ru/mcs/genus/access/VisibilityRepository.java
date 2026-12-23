package ru.mcs.genus.access;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.AbstractMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Repository
public class VisibilityRepository {

    /**
     * anc: корни рода и все их кровные предки.
     * vis: потомки каждого предка (по кровным связям parentchild) плюс корни веток SUBTREE и их потомки.
     * limited: ограниченный доступ -- вторые (не видимые) кровные родители видимых людей и партнёры по паре.
     */
    private static final String SQL = ""
            + "WITH RECURSIVE "
            + "anc(guid) AS ( "
            + "  SELECT p.guid FROM mt_data p "
            + "   WHERE p.org_id = :o AND p.is_deleted = FALSE AND p.guid IN (:kinRoots) "
            + "  UNION "
            + "  SELECT e.person1_guid FROM rel_edge e JOIN anc a ON e.person2_guid = a.guid "
            + "   WHERE e.org_id = :o AND e.rel_type = 'parentchild' AND e.is_blood "
            + "), "
            + "vis(guid) AS ( "
            + "  (SELECT guid FROM anc "
            + "   UNION "
            + "   SELECT p.guid FROM mt_data p "
            + "    WHERE p.org_id = :o AND p.is_deleted = FALSE AND p.guid IN (:subRoots)) "
            + "  UNION "
            + "  SELECT e.person2_guid FROM rel_edge e JOIN vis v ON e.person1_guid = v.guid "
            + "   WHERE e.org_id = :o AND e.rel_type = 'parentchild' AND e.is_blood "
            + "), "
            + "limited(guid, level) AS ( "
            + "  SELECT e.person1_guid, 'LIMITED_PARENT' FROM rel_edge e JOIN vis v ON e.person2_guid = v.guid "
            + "   WHERE e.org_id = :o AND e.rel_type = 'parentchild' AND e.is_blood "
            + "  UNION "
            + "  SELECT CASE WHEN e.person1_guid = v.guid THEN e.person2_guid ELSE e.person1_guid END, "
            + "         'LIMITED_PARTNER' "
            + "    FROM rel_edge e JOIN vis v ON v.guid IN (e.person1_guid, e.person2_guid) "
            + "   WHERE e.org_id = :o AND e.rel_type = 'couple' "
            + ") "
            + "SELECT v.guid, 'FULL' AS level FROM vis v "
            + "  JOIN mt_data d ON d.org_id = :o AND d.guid = v.guid AND d.is_deleted = FALSE "
            + "UNION ALL "
            + "SELECT l.guid, l.level FROM limited l "
            + "  JOIN mt_data d ON d.org_id = :o AND d.guid = l.guid AND d.is_deleted = FALSE "
            + " WHERE l.guid NOT IN (SELECT guid FROM vis)";

    private final JdbcClient jdbc;

    public VisibilityRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Map.Entry<UUID, AccessLevel>> compute(int orgId, List<UUID> kinRoots, List<UUID> subtreeRoots) {
        return jdbc.sql(SQL)
                .param("o", orgId)
                .param("kinRoots", kinRoots)
                .param("subRoots", subtreeRoots)
                .query((rs, i) -> (Map.Entry<UUID, AccessLevel>) new AbstractMap.SimpleEntry<>(
                        rs.getObject("guid", UUID.class), AccessLevel.valueOf(rs.getString("level"))))
                .list();
    }
}
