package ru.mcs.genus.pivot.repo;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Repository
public class RecordTypeRepository {

    public record RecordTypeRow(int rtId, int objId, String apiName, String label, boolean active, boolean isDefault) {
    }

    private final JdbcClient jdbc;

    public RecordTypeRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static RecordTypeRow row(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new RecordTypeRow(rs.getInt("rt_id"), rs.getInt("obj_id"), rs.getString("api_name"),
                rs.getString("label"), rs.getBoolean("is_active"), rs.getBoolean("is_default"));
    }

    public Optional<RecordTypeRow> findByName(int orgId, int objId, String apiName) {
        return jdbc.sql("SELECT * FROM record_type WHERE org_id = :o AND obj_id = :obj AND api_name = :n")
                .param("o", orgId)
                .param("obj", objId)
                .param("n", apiName)
                .query((rs, i) -> row(rs))
                .optional();
    }

    public Optional<RecordTypeRow> findById(int orgId, int rtId) {
        return jdbc.sql("SELECT * FROM record_type WHERE org_id = :o AND rt_id = :id")
                .param("o", orgId)
                .param("id", rtId)
                .query((rs, i) -> row(rs))
                .optional();
    }

    public List<RecordTypeRow> list(int orgId, int objId) {
        return jdbc.sql("SELECT * FROM record_type WHERE org_id = :o AND obj_id = :obj ORDER BY rt_id")
                .param("o", orgId)
                .param("obj", objId)
                .query((rs, i) -> row(rs))
                .list();
    }

    public int insert(int orgId, int objId, String apiName, String label, boolean isDefault) {
        return jdbc.sql("INSERT INTO record_type (org_id, obj_id, api_name, label, is_default) "
                        + "VALUES (:o, :obj, :n, :l, :d) RETURNING rt_id")
                .param("o", orgId)
                .param("obj", objId)
                .param("n", apiName)
                .param("l", label, Types.VARCHAR)
                .param("d", isDefault)
                .query(Integer.class)
                .single();
    }

    public void clearDefault(int orgId, int objId) {
        jdbc.sql("UPDATE record_type SET is_default = FALSE WHERE org_id = :o AND obj_id = :obj")
                .param("o", orgId)
                .param("obj", objId)
                .update();
    }

    public Optional<Integer> defaultFor(int orgId, int objId) {
        return jdbc.sql("SELECT rt_id FROM record_type WHERE org_id = :o AND obj_id = :obj "
                        + "AND is_default AND is_active ORDER BY rt_id LIMIT 1")
                .param("o", orgId)
                .param("obj", objId)
                .query(Integer.class)
                .optional();
    }

    /** Допустимые значения picklist для типа записи; пустое множество означает отсутствие ограничений. */
    public Set<String> allowedValues(int rtId, int fieldId) {
        return new HashSet<>(jdbc.sql("SELECT pv.api_name FROM record_type_picklist_value r "
                        + "JOIN picklist_value pv ON pv.value_id = r.value_id "
                        + "WHERE r.rt_id = :rt AND r.field_id = :f")
                .param("rt", rtId)
                .param("f", fieldId)
                .query(String.class)
                .list());
    }

    public void replaceAllowed(int rtId, int fieldId, List<Integer> valueIds) {
        jdbc.sql("DELETE FROM record_type_picklist_value WHERE rt_id = :rt AND field_id = :f")
                .param("rt", rtId)
                .param("f", fieldId)
                .update();
        for (Integer id : valueIds) {
            jdbc.sql("INSERT INTO record_type_picklist_value (rt_id, field_id, value_id) VALUES (:rt, :f, :v)")
                    .param("rt", rtId)
                    .param("f", fieldId)
                    .param("v", id)
                    .update();
        }
    }

    public Map<String, Integer> valueIds(Integer gvsId, Integer fieldId) {
        Map<String, Integer> result = new HashMap<>();
        String col = gvsId != null ? "gvs_id" : "field_id";
        int key = gvsId != null ? gvsId : fieldId;
        jdbc.sql("SELECT value_id, api_name FROM picklist_value WHERE is_active AND " + col + " = :k")
                .param("k", key)
                .query((rs, i) -> {
                    result.put(rs.getString("api_name"), rs.getInt("value_id"));
                    return 0;
                })
                .list();
        return result;
    }
}
