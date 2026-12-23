package ru.mcs.genus.pivot.repo;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import ru.mcs.genus.pivot.model.MtRecord;

import java.sql.Types;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

@Repository
public class RecordRepository {

    private static final String COLS = IntStream.range(0, MtRecord.SLOTS)
            .mapToObj(i -> "value" + i).collect(Collectors.joining(", "));
    private static final String PARAMS = IntStream.range(0, MtRecord.SLOTS)
            .mapToObj(i -> ":v" + i).collect(Collectors.joining(", "));
    private static final String SETS = IntStream.range(0, MtRecord.SLOTS)
            .mapToObj(i -> "value" + i + " = :v" + i).collect(Collectors.joining(", "));

    private final JdbcClient jdbc;
    private final ObjectMapper json;

    public RecordRepository(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public void insert(MtRecord r, UUID by) {
        JdbcClient.StatementSpec spec = jdbc.sql("INSERT INTO mt_data (org_id, guid, obj_id, rt_id, name, "
                        + COLS + ", sources_meta, is_private, created_by, modified_by) VALUES (:o, :g, :obj, :rt, :n, "
                        + PARAMS + ", CAST(:sm AS jsonb), :priv, :by, :by)")
                .param("o", r.getOrgId())
                .param("g", r.getGuid())
                .param("obj", r.getObjId())
                .param("rt", r.getRtId(), Types.INTEGER)
                .param("n", r.getName(), Types.VARCHAR)
                .param("sm", toJson(r.getSourcesMeta()))
                .param("priv", r.isPriv())
                .param("by", by, Types.OTHER);
        bindSlots(spec, r).update();
    }

    public void update(MtRecord r, UUID by) {
        JdbcClient.StatementSpec spec = jdbc.sql("UPDATE mt_data SET rt_id = :rt, name = :n, " + SETS
                        + ", sources_meta = CAST(:sm AS jsonb), is_private = :priv, "
                        + "modified_at = NOW(), modified_by = :by WHERE org_id = :o AND guid = :g")
                .param("o", r.getOrgId())
                .param("g", r.getGuid())
                .param("rt", r.getRtId(), Types.INTEGER)
                .param("n", r.getName(), Types.VARCHAR)
                .param("sm", toJson(r.getSourcesMeta()))
                .param("priv", r.isPriv())
                .param("by", by, Types.OTHER);
        bindSlots(spec, r).update();
    }

    public Optional<MtRecord> find(int orgId, UUID guid) {
        return jdbc.sql("SELECT * FROM mt_data WHERE org_id = :o AND guid = :g AND is_deleted = FALSE")
                .param("o", orgId)
                .param("g", guid)
                .query(mapper())
                .optional();
    }

    public void softDelete(int orgId, UUID guid, UUID by) {
        jdbc.sql("UPDATE mt_data SET is_deleted = TRUE, deleted_at = NOW(), modified_at = NOW(), "
                        + "modified_by = :by WHERE org_id = :o AND guid = :g")
                .param("o", orgId)
                .param("g", guid)
                .param("by", by, Types.OTHER)
                .update();
    }

    private JdbcClient.StatementSpec bindSlots(JdbcClient.StatementSpec spec, MtRecord r) {
        for (int i = 0; i < MtRecord.SLOTS; i++) {
            spec = spec.param("v" + i, r.getValue(i), Types.VARCHAR);
        }
        return spec;
    }

    private RowMapper<MtRecord> mapper() {
        return (rs, rowNum) -> {
            MtRecord r = new MtRecord();
            r.setOrgId(rs.getInt("org_id"));
            r.setGuid(rs.getObject("guid", UUID.class));
            r.setObjId(rs.getInt("obj_id"));
            r.setRtId(rs.getObject("rt_id", Integer.class));
            r.setName(rs.getString("name"));
            r.setPriv(rs.getBoolean("is_private"));
            for (int i = 0; i < MtRecord.SLOTS; i++) {
                r.setValue(i, rs.getString("value" + i));
            }
            r.setSourcesMeta(fromJson(rs.getString("sources_meta")));
            return r;
        };
    }

    private String toJson(Map<String, Object> map) {
        try {
            return json.writeValueAsString(map);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private Map<String, Object> fromJson(String s) {
        try {
            return json.readValue(s, new TypeReference<Map<String, Object>>() {
            });
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
