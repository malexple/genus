package ru.mcs.genus.access;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class RecordLinkRepository {

    private final JdbcClient jdbc;

    public RecordLinkRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Записи объекта objName, у которых lookup-поле fieldName указывает на target (через индекс). */
    public List<UUID> findReferencing(int orgId, String objName, String fieldName, UUID target) {
        return jdbc.sql("SELECT i.guid FROM mt_objects o "
                        + "JOIN mt_fields f ON f.org_id = o.org_id AND f.obj_id = o.obj_id AND f.field_name = :f "
                        + "JOIN mt_indexes i ON i.org_id = o.org_id AND i.obj_id = o.obj_id "
                        + "AND i.field_num = f.field_num AND i.sub_key = 0 "
                        + "JOIN mt_data d ON d.org_id = i.org_id AND d.guid = i.guid AND d.is_deleted = FALSE "
                        + "WHERE o.org_id = :o AND o.obj_name = :obj AND i.string_value = :t")
                .param("f", fieldName)
                .param("o", orgId)
                .param("obj", objName)
                .param("t", target.toString())
                .query(UUID.class)
                .list();
    }

    public Optional<UUID> createdBy(int orgId, UUID guid) {
        return jdbc.sql("SELECT created_by FROM mt_data WHERE org_id = :o AND guid = :g")
                .param("o", orgId)
                .param("g", guid)
                .query((rs, i) -> rs.getObject("created_by", UUID.class))
                .optional();
    }

    public Map<Integer, String> objectNames(int orgId) {
        Map<Integer, String> result = new HashMap<>();
        jdbc.sql("SELECT obj_id, obj_name FROM mt_objects WHERE org_id = :o")
                .param("o", orgId)
                .query((rs, i) -> {
                    result.put(rs.getInt("obj_id"), rs.getString("obj_name"));
                    return 0;
                })
                .list();
        return result;
    }
}
