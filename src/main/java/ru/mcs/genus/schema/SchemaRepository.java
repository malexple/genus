package ru.mcs.genus.schema;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import ru.mcs.genus.pivot.model.IndexRow;
import ru.mcs.genus.schema.SchemaDto.FieldInfo;
import ru.mcs.genus.schema.SchemaDto.GlobalSetInfo;
import ru.mcs.genus.schema.SchemaDto.ObjectSummary;
import ru.mcs.genus.schema.SchemaDto.PickValue;

import java.sql.Types;
import java.util.AbstractMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
public class SchemaRepository {

    private static final String OBJECT_SQL = "SELECT o.obj_id, o.obj_name, o.label, o.plural_label, o.description, "
            + "o.is_custom, o.is_active, (SELECT count(*) FROM mt_fields f WHERE f.obj_id = o.obj_id) AS field_count "
            + "FROM mt_objects o WHERE o.org_id = :o";

    private final JdbcClient jdbc;

    public SchemaRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<ObjectSummary> listObjects(int orgId) {
        return jdbc.sql(OBJECT_SQL + " ORDER BY o.is_custom, o.obj_name")
                .param("o", orgId)
                .query((rs, i) -> summary(rs))
                .list();
    }

    public Optional<ObjectSummary> findObject(int orgId, String name) {
        return jdbc.sql(OBJECT_SQL + " AND o.obj_name = :n")
                .param("o", orgId)
                .param("n", name)
                .query((rs, i) -> summary(rs))
                .optional();
    }

    private static ObjectSummary summary(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new ObjectSummary(rs.getInt("obj_id"), rs.getString("obj_name"), rs.getString("label"),
                rs.getString("plural_label"), rs.getString("description"), rs.getBoolean("is_custom"),
                rs.getBoolean("is_active"), rs.getInt("field_count"));
    }

    public void updateObject(int orgId, int objId, String label, String pluralLabel, String description) {
        jdbc.sql("UPDATE mt_objects SET label = :l, plural_label = :p, description = :d, modified_at = NOW() "
                        + "WHERE org_id = :o AND obj_id = :id")
                .param("l", label, Types.VARCHAR)
                .param("p", pluralLabel, Types.VARCHAR)
                .param("d", description, Types.VARCHAR)
                .param("o", orgId)
                .param("id", objId)
                .update();
    }

    public List<FieldInfo> fieldInfos(int orgId, int objId) {
        return jdbc.sql("SELECT f.*, r.obj_name AS ref_name, g.api_name AS gvs_name FROM mt_fields f "
                        + "LEFT JOIN mt_objects r ON r.obj_id = f.reference_obj_id "
                        + "LEFT JOIN global_value_set g ON g.gvs_id = f.gvs_id "
                        + "WHERE f.org_id = :o AND f.obj_id = :obj ORDER BY f.field_num")
                .param("o", orgId)
                .param("obj", objId)
                .query((rs, i) -> new FieldInfo(rs.getInt("field_id"), rs.getString("field_name"),
                        rs.getString("label"), rs.getString("data_type"), rs.getInt("field_num"),
                        rs.getBoolean("is_indexed"), rs.getBoolean("is_unique"), rs.getBoolean("is_required"),
                        rs.getBoolean("is_custom"), rs.getString("ref_name"), rs.getString("gvs_name"),
                        rs.getObject("length", Integer.class), rs.getString("help_text"), List.of()))
                .list();
    }

    public void updateField(int fieldId, String label, String helpText, boolean required, Integer length) {
        jdbc.sql("UPDATE mt_fields SET label = :l, help_text = :h, is_required = :r, length = :len, "
                        + "modified_at = NOW() WHERE field_id = :id")
                .param("l", label, Types.VARCHAR)
                .param("h", helpText, Types.VARCHAR)
                .param("r", required)
                .param("len", length, Types.INTEGER)
                .param("id", fieldId)
                .update();
    }

    public void setHelp(int fieldId, String helpText) {
        jdbc.sql("UPDATE mt_fields SET help_text = :h WHERE field_id = :id")
                .param("h", helpText, Types.VARCHAR)
                .param("id", fieldId)
                .update();
    }

    public void setIndexed(int fieldId, boolean indexed) {
        jdbc.sql("UPDATE mt_fields SET is_indexed = :i, modified_at = NOW() WHERE field_id = :id")
                .param("i", indexed)
                .param("id", fieldId)
                .update();
    }

    public List<Map.Entry<UUID, String>> scanValues(int orgId, int objId, int slot) {
        return jdbc.sql("SELECT guid, value" + slot + " AS v FROM mt_data WHERE org_id = :o AND obj_id = :obj "
                        + "AND is_deleted = FALSE AND value" + slot + " IS NOT NULL")
                .param("o", orgId)
                .param("obj", objId)
                .query((rs, i) -> (Map.Entry<UUID, String>) new AbstractMap.SimpleEntry<>(
                        rs.getObject("guid", UUID.class), rs.getString("v")))
                .list();
    }

    public void deleteIndexRows(int orgId, int objId, int fieldNum) {
        jdbc.sql("DELETE FROM mt_indexes WHERE org_id = :o AND obj_id = :obj AND field_num = :f")
                .param("o", orgId)
                .param("obj", objId)
                .param("f", fieldNum)
                .update();
    }

    public void insertIndexRow(int orgId, int objId, UUID guid, IndexRow r) {
        jdbc.sql("INSERT INTO mt_indexes (org_id, obj_id, field_num, sub_key, guid, string_value, num_value, date_value) "
                        + "VALUES (:o, :obj, :f, :s, :g, :sv, :nv, :dv)")
                .param("o", orgId)
                .param("obj", objId)
                .param("f", r.fieldNum())
                .param("s", r.subKey())
                .param("g", guid)
                .param("sv", r.stringValue(), Types.VARCHAR)
                .param("nv", r.numValue(), Types.NUMERIC)
                .param("dv", r.dateValue(), Types.TIMESTAMP_WITH_TIMEZONE)
                .update();
    }

    public Optional<Integer> findGvs(int orgId, String name) {
        return jdbc.sql("SELECT gvs_id FROM global_value_set WHERE org_id = :o AND api_name = :n")
                .param("o", orgId)
                .param("n", name)
                .query(Integer.class)
                .optional();
    }

    public int insertGvs(int orgId, String name, String label) {
        return jdbc.sql("INSERT INTO global_value_set (org_id, api_name, label) VALUES (:o, :n, :l) RETURNING gvs_id")
                .param("o", orgId)
                .param("n", name)
                .param("l", label, Types.VARCHAR)
                .query(Integer.class)
                .single();
    }

    public List<GlobalSetInfo> listGvs(int orgId) {
        return jdbc.sql("SELECT g.api_name, g.label, (SELECT count(*) FROM picklist_value v WHERE v.gvs_id = g.gvs_id) AS n "
                        + "FROM global_value_set g WHERE g.org_id = :o ORDER BY g.api_name")
                .param("o", orgId)
                .query((rs, i) -> new GlobalSetInfo(rs.getString("api_name"), rs.getString("label"), rs.getInt("n")))
                .list();
    }

    public int nextSort(Integer gvsId, Integer fieldId) {
        String col = gvsId != null ? "gvs_id" : "field_id";
        int key = gvsId != null ? gvsId : fieldId;
        return jdbc.sql("SELECT COALESCE(MAX(sort_order), 0) + 1 FROM picklist_value WHERE " + col + " = :k")
                .param("k", key)
                .query(Integer.class)
                .single();
    }

    public boolean valueExists(Integer gvsId, Integer fieldId, String apiName) {
        String col = gvsId != null ? "gvs_id" : "field_id";
        int key = gvsId != null ? gvsId : fieldId;
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM picklist_value WHERE " + col + " = :k AND api_name = :n)")
                .param("k", key)
                .param("n", apiName)
                .query(Boolean.class)
                .single();
    }

    public int insertValue(int orgId, Integer gvsId, Integer fieldId, String apiName, int sort) {
        return jdbc.sql("INSERT INTO picklist_value (org_id, gvs_id, field_id, api_name, sort_order) "
                        + "VALUES (:o, :g, :f, :n, :s) RETURNING value_id")
                .param("o", orgId)
                .param("g", gvsId, Types.INTEGER)
                .param("f", fieldId, Types.INTEGER)
                .param("n", apiName)
                .param("s", sort)
                .query(Integer.class)
                .single();
    }

    public void upsertValueTranslation(int valueId, String locale, String label) {
        jdbc.sql("INSERT INTO picklist_value_translation (value_id, locale, label) VALUES (:v, :l, :t) "
                        + "ON CONFLICT (value_id, locale) DO UPDATE SET label = EXCLUDED.label")
                .param("v", valueId)
                .param("l", locale)
                .param("t", label)
                .update();
    }

    public void upsertTranslation(int orgId, String entityType, int entityId, String attr, String locale, String text) {
        jdbc.sql("INSERT INTO mt_translation (org_id, entity_type, entity_id, attr, locale, text) "
                        + "VALUES (:o, :t, :e, :a, :l, :x) "
                        + "ON CONFLICT (org_id, entity_type, entity_id, attr, locale) DO UPDATE SET text = EXCLUDED.text")
                .param("o", orgId)
                .param("t", entityType)
                .param("e", entityId)
                .param("a", attr)
                .param("l", locale)
                .param("x", text)
                .update();
    }

    public List<PickValue> values(Integer gvsId, Integer fieldId) {
        String col = gvsId != null ? "gvs_id" : "field_id";
        int key = gvsId != null ? gvsId : fieldId;
        Map<Integer, PickValue> byId = new LinkedHashMap<>();
        jdbc.sql("SELECT v.value_id, v.api_name, v.is_active, t.locale, t.label FROM picklist_value v "
                        + "LEFT JOIN picklist_value_translation t ON t.value_id = v.value_id "
                        + "WHERE v." + col + " = :k ORDER BY v.sort_order, v.value_id")
                .param("k", key)
                .query((rs, i) -> {
                    int id = rs.getInt("value_id");
                    PickValue pv = byId.computeIfAbsent(id, k -> {
                        try {
                            return new PickValue(id, rs.getString("api_name"), rs.getBoolean("is_active"),
                                    new LinkedHashMap<>());
                        } catch (java.sql.SQLException e) {
                            throw new IllegalStateException(e);
                        }
                    });
                    String locale = rs.getString("locale");
                    if (locale != null) {
                        pv.labels().put(locale, rs.getString("label"));
                    }
                    return 0;
                })
                .list();
        return List.copyOf(byId.values());
    }
}
