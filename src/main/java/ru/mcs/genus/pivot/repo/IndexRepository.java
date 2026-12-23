package ru.mcs.genus.pivot.repo;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import ru.mcs.genus.pivot.model.IndexRow;

import java.sql.Types;
import java.util.List;
import java.util.UUID;

@Repository
public class IndexRepository {

    private final JdbcClient jdbc;

    public IndexRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void replace(int orgId, int objId, UUID guid, List<IndexRow> rows) {
        jdbc.sql("DELETE FROM mt_indexes WHERE org_id = :o AND guid = :g")
                .param("o", orgId)
                .param("g", guid)
                .update();
        for (IndexRow r : rows) {
            jdbc.sql("INSERT INTO mt_indexes (org_id, obj_id, field_num, sub_key, guid, "
                            + "string_value, num_value, date_value) VALUES (:o, :obj, :f, :s, :g, :sv, :nv, :dv)")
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
    }

    public boolean existsOther(int orgId, int objId, IndexRow row, UUID excludeGuid) {
        String column;
        Object value;
        if (row.stringValue() != null) {
            column = "string_value";
            value = row.stringValue();
        } else if (row.numValue() != null) {
            column = "num_value";
            value = row.numValue();
        } else {
            column = "date_value";
            value = row.dateValue();
        }
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM mt_indexes i JOIN mt_data d "
                        + "ON d.org_id = i.org_id AND d.guid = i.guid "
                        + "WHERE i.org_id = :o AND i.obj_id = :obj AND i.field_num = :f AND i.sub_key = :s "
                        + "AND i." + column + " = :v AND i.guid <> :g AND d.is_deleted = FALSE)")
                .param("o", orgId)
                .param("obj", objId)
                .param("f", row.fieldNum())
                .param("s", row.subKey())
                .param("v", value)
                .param("g", excludeGuid)
                .query(Boolean.class)
                .single();
    }

    public void addHistory(int orgId, int objId, UUID guid, int fieldNum, String oldValue,
                           String newValue, String dataType, UUID by) {
        jdbc.sql("INSERT INTO mt_field_history (org_id, obj_id, guid, field_num, old_value, new_value, "
                        + "data_type, changed_by) VALUES (:o, :obj, :g, :f, :ov, :nv, :t, :by)")
                .param("o", orgId)
                .param("obj", objId)
                .param("g", guid)
                .param("f", fieldNum)
                .param("ov", oldValue, Types.VARCHAR)
                .param("nv", newValue, Types.VARCHAR)
                .param("t", dataType)
                .param("by", by, Types.OTHER)
                .update();
    }
}
