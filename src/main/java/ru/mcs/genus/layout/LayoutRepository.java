package ru.mcs.genus.layout;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import ru.mcs.genus.layout.LayoutDto.AssignmentInfo;
import ru.mcs.genus.layout.LayoutDto.Definition;

import java.sql.Types;
import java.util.List;
import java.util.Optional;

@Repository
public class LayoutRepository {

    public record LayoutRow(int layoutId, String name, String label, Definition definition) {
    }

    public record InboundLookup(String objName, String pluralLabel, String fieldName) {
    }

    private final JdbcClient jdbc;
    private final ObjectMapper json;

    public LayoutRepository(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    private LayoutRow row(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new LayoutRow(rs.getInt("layout_id"), rs.getString("api_name"), rs.getString("label"),
                parse(rs.getString("def")));
    }

    public Optional<LayoutRow> findByName(int orgId, int objId, String name) {
        return jdbc.sql("SELECT layout_id, api_name, label, CAST(definition AS TEXT) AS def FROM page_layout "
                        + "WHERE org_id = :o AND obj_id = :obj AND api_name = :n")
                .param("o", orgId)
                .param("obj", objId)
                .param("n", name)
                .query((rs, i) -> row(rs))
                .optional();
    }

    public List<LayoutRow> list(int orgId, int objId) {
        return jdbc.sql("SELECT layout_id, api_name, label, CAST(definition AS TEXT) AS def FROM page_layout "
                        + "WHERE org_id = :o AND obj_id = :obj ORDER BY api_name")
                .param("o", orgId)
                .param("obj", objId)
                .query((rs, i) -> row(rs))
                .list();
    }

    public void upsert(int orgId, int objId, String name, String label, Definition def) {
        jdbc.sql("INSERT INTO page_layout (org_id, obj_id, api_name, label, definition) "
                        + "VALUES (:o, :obj, :n, :l, CAST(:d AS jsonb)) "
                        + "ON CONFLICT (org_id, obj_id, api_name) DO UPDATE "
                        + "SET label = EXCLUDED.label, definition = EXCLUDED.definition, modified_at = NOW()")
                .param("o", orgId)
                .param("obj", objId)
                .param("n", name)
                .param("l", label, Types.VARCHAR)
                .param("d", write(def))
                .update();
    }

    public List<AssignmentInfo> assignments(int orgId, int objId) {
        return jdbc.sql("SELECT a.assignment_id, l.api_name AS layout, r.api_name AS rt, a.role "
                        + "FROM layout_assignment a JOIN page_layout l ON l.layout_id = a.layout_id "
                        + "LEFT JOIN record_type r ON r.rt_id = a.rt_id "
                        + "WHERE a.org_id = :o AND a.obj_id = :obj ORDER BY a.assignment_id")
                .param("o", orgId)
                .param("obj", objId)
                .query((rs, i) -> new AssignmentInfo(rs.getInt("assignment_id"), rs.getString("layout"),
                        rs.getString("rt"), rs.getString("role")))
                .list();
    }

    public void assign(int orgId, int objId, Integer rtId, String role, int layoutId) {
        jdbc.sql("DELETE FROM layout_assignment WHERE org_id = :o AND obj_id = :obj "
                        + "AND COALESCE(rt_id, 0) = COALESCE(:rt, 0) AND COALESCE(role, '') = COALESCE(:role, '')")
                .param("o", orgId)
                .param("obj", objId)
                .param("rt", rtId, Types.INTEGER)
                .param("role", role, Types.VARCHAR)
                .update();
        jdbc.sql("INSERT INTO layout_assignment (org_id, obj_id, rt_id, role, layout_id) "
                        + "VALUES (:o, :obj, :rt, :role, :l)")
                .param("o", orgId)
                .param("obj", objId)
                .param("rt", rtId, Types.INTEGER)
                .param("role", role, Types.VARCHAR)
                .param("l", layoutId)
                .update();
    }

    public void unassign(int orgId, int assignmentId) {
        jdbc.sql("DELETE FROM layout_assignment WHERE org_id = :o AND assignment_id = :id")
                .param("o", orgId)
                .param("id", assignmentId)
                .update();
    }

    public Optional<LayoutRow> resolve(int orgId, int objId, Integer rtId, String role) {
        return jdbc.sql("SELECT l.layout_id, l.api_name, l.label, CAST(l.definition AS TEXT) AS def "
                        + "FROM layout_assignment a JOIN page_layout l ON l.layout_id = a.layout_id "
                        + "WHERE a.org_id = :o AND a.obj_id = :obj "
                        + "AND (a.rt_id IS NULL OR a.rt_id = :rt) AND (a.role IS NULL OR a.role = :role) "
                        + "ORDER BY (a.rt_id IS NOT NULL) DESC, (a.role IS NOT NULL) DESC LIMIT 1")
                .param("o", orgId)
                .param("obj", objId)
                .param("rt", rtId, Types.INTEGER)
                .param("role", role)
                .query((rs, i) -> row(rs))
                .optional();
    }

    public List<InboundLookup> inboundLookups(int orgId, int objId) {
        return jdbc.sql("SELECT o.obj_name, o.plural_label, f.field_name FROM mt_fields f "
                        + "JOIN mt_objects o ON o.obj_id = f.obj_id "
                        + "WHERE f.org_id = :o AND f.reference_obj_id = :obj AND f.data_type = 'lookup' "
                        + "ORDER BY o.obj_name, f.field_num")
                .param("o", orgId)
                .param("obj", objId)
                .query((rs, i) -> new InboundLookup(rs.getString("obj_name"), rs.getString("plural_label"),
                        rs.getString("field_name")))
                .list();
    }

    private Definition parse(String text) {
        try {
            return json.readValue(text, Definition.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Corrupt layout definition", e);
        }
    }

    private String write(Definition def) {
        try {
            return json.writeValueAsString(def);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
