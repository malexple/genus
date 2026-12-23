package ru.mcs.genus.pivot.repo;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import ru.mcs.genus.pivot.model.FieldType;
import ru.mcs.genus.pivot.model.MtField;
import ru.mcs.genus.pivot.model.MtObject;

import java.sql.Types;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Repository
public class MetadataRepository {

    private final JdbcClient jdbc;

    public MetadataRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<MtObject> findObject(int orgId, String objName) {
        return jdbc.sql("SELECT * FROM mt_objects WHERE org_id = :o AND obj_name = :n")
                .param("o", orgId)
                .param("n", objName)
                .query((rs, i) -> new MtObject(rs.getInt("obj_id"), rs.getInt("org_id"),
                        rs.getString("obj_name"), rs.getString("label"), rs.getString("plural_label"),
                        rs.getBoolean("is_custom"), rs.getBoolean("is_active")))
                .optional();
    }

    public int insertObject(int orgId, String objName, String label, String pluralLabel,
                            String description, boolean custom) {
        return jdbc.sql("INSERT INTO mt_objects (org_id, obj_name, label, plural_label, description, is_custom) "
                        + "VALUES (:o, :n, :l, :p, :d, :c) RETURNING obj_id")
                .param("o", orgId)
                .param("n", objName)
                .param("l", label, Types.VARCHAR)
                .param("p", pluralLabel, Types.VARCHAR)
                .param("d", description, Types.VARCHAR)
                .param("c", custom)
                .query(Integer.class)
                .single();
    }

    public List<MtField> fieldsOf(int orgId, int objId) {
        return jdbc.sql("SELECT * FROM mt_fields WHERE org_id = :o AND obj_id = :obj ORDER BY field_num")
                .param("o", orgId)
                .param("obj", objId)
                .query((rs, i) -> new MtField(rs.getInt("field_id"), rs.getInt("org_id"), rs.getInt("obj_id"),
                        rs.getString("field_name"), rs.getString("label"),
                        FieldType.fromApi(rs.getString("data_type")), rs.getInt("field_num"),
                        rs.getBoolean("is_indexed"), rs.getBoolean("is_unique"), rs.getBoolean("is_required"),
                        rs.getObject("reference_obj_id", Integer.class),
                        rs.getObject("gvs_id", Integer.class),
                        rs.getObject("length", Integer.class)))
                .list();
    }

    public int insertField(MtField f, String label) {
        return jdbc.sql("INSERT INTO mt_fields (org_id, obj_id, field_name, label, data_type, field_num, "
                        + "is_indexed, is_unique, is_required, reference_obj_id, gvs_id, length) "
                        + "VALUES (:o, :obj, :n, :l, :t, :num, :ix, :uq, :rq, :ref, :gvs, :len) RETURNING field_id")
                .param("o", f.orgId())
                .param("obj", f.objId())
                .param("n", f.fieldName())
                .param("l", label, Types.VARCHAR)
                .param("t", f.type().apiName())
                .param("num", f.fieldNum())
                .param("ix", f.indexed())
                .param("uq", f.unique())
                .param("rq", f.required())
                .param("ref", f.referenceObjId(), Types.INTEGER)
                .param("gvs", f.gvsId(), Types.INTEGER)
                .param("len", f.length(), Types.INTEGER)
                .query(Integer.class)
                .single();
    }

    public Set<String> picklistValues(int fieldId, Integer gvsId) {
        List<String> values;
        if (gvsId != null) {
            values = jdbc.sql("SELECT api_name FROM picklist_value WHERE is_active AND gvs_id = :g")
                    .param("g", gvsId)
                    .query(String.class)
                    .list();
        } else {
            values = jdbc.sql("SELECT api_name FROM picklist_value WHERE is_active AND field_id = :f")
                    .param("f", fieldId)
                    .query(String.class)
                    .list();
        }
        return new HashSet<>(values);
    }
}
