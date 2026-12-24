package ru.mcs.genus.archive;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public class SelectionRepository {

    public record ParentRow(UUID child, UUID parent, String gender) {
    }

    public record ChildRow(UUID parent, UUID child) {
    }

    private final JdbcClient jdbc;

    public SelectionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Кровные родители с полом (в нижнем регистре, как в индексе: male/female). */
    public List<ParentRow> parents(int orgId, Collection<UUID> children) {
        if (children.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT e.person2_guid AS child, e.person1_guid AS parent, g.string_value AS gender "
                        + "FROM rel_edge e LEFT JOIN ("
                        + "  SELECT i.guid, i.string_value FROM mt_objects o "
                        + "  JOIN mt_fields f ON f.org_id = o.org_id AND f.obj_id = o.obj_id AND f.field_name = 'Gender' "
                        + "  JOIN mt_indexes i ON i.org_id = o.org_id AND i.obj_id = o.obj_id "
                        + "   AND i.field_num = f.field_num AND i.sub_key = 0 "
                        + "  WHERE o.org_id = :o AND o.obj_name = 'Person') g ON g.guid = e.person1_guid "
                        + "WHERE e.org_id = :o AND e.rel_type = 'parentchild' AND e.is_blood "
                        + "AND e.person2_guid IN (:children)")
                .param("o", orgId)
                .param("children", List.copyOf(children))
                .query((rs, i) -> new ParentRow(rs.getObject("child", UUID.class), rs.getObject("parent", UUID.class),
                        rs.getString("gender")))
                .list();
    }

    public List<ChildRow> children(int orgId, Collection<UUID> parents) {
        if (parents.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT e.person1_guid AS parent, e.person2_guid AS child FROM rel_edge e "
                        + "WHERE e.org_id = :o AND e.rel_type = 'parentchild' AND e.is_blood "
                        + "AND e.person1_guid IN (:parents)")
                .param("o", orgId)
                .param("parents", List.copyOf(parents))
                .query((rs, i) -> new ChildRow(rs.getObject("parent", UUID.class), rs.getObject("child", UUID.class)))
                .list();
    }
}
