package ru.mcs.genus.files;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class AttachmentRepository {

    public record Row(UUID id, int orgId, UUID recordGuid, String kind, String fileName, String contentType,
                      long size, String sha256, String storageKey, String thumbKey, String title,
                      String description, boolean primary, OffsetDateTime uploadedAt) {
    }

    private static final RowMapper<Row> MAPPER = (rs, i) -> new Row(
            rs.getObject("attachment_id", UUID.class), rs.getInt("org_id"), rs.getObject("record_guid", UUID.class),
            rs.getString("kind"), rs.getString("file_name"), rs.getString("content_type"), rs.getLong("size_bytes"),
            rs.getString("sha256"), rs.getString("storage_key"), rs.getString("thumb_key"), rs.getString("title"),
            rs.getString("description"), rs.getBoolean("is_primary"), rs.getObject("uploaded_at", OffsetDateTime.class));

    private final JdbcClient jdbc;

    public AttachmentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public UUID insert(int orgId, UUID recordGuid, String kind, String fileName, String contentType, long size,
                       String sha256, String storageKey, String thumbKey, String title, String description,
                       UUID uploadedBy) {
        return jdbc.sql("INSERT INTO attachment (org_id, record_guid, kind, file_name, content_type, size_bytes, "
                        + "sha256, storage_key, thumb_key, title, description, uploaded_by) "
                        + "VALUES (:o, :r, :k, :fn, :ct, :sz, :sha, :sk, :tk, :t, :d, :u) RETURNING attachment_id")
                .param("o", orgId)
                .param("r", recordGuid)
                .param("k", kind)
                .param("fn", fileName)
                .param("ct", contentType)
                .param("sz", size)
                .param("sha", sha256)
                .param("sk", storageKey)
                .param("tk", thumbKey, Types.VARCHAR)
                .param("t", title, Types.VARCHAR)
                .param("d", description, Types.VARCHAR)
                .param("u", uploadedBy, Types.OTHER)
                .query(UUID.class)
                .single();
    }

    public Optional<Row> find(int orgId, UUID id) {
        return jdbc.sql("SELECT * FROM attachment WHERE org_id = :o AND attachment_id = :id AND is_deleted = FALSE")
                .param("o", orgId)
                .param("id", id)
                .query(MAPPER)
                .optional();
    }

    public List<Row> listByRecord(int orgId, UUID recordGuid) {
        return jdbc.sql("SELECT * FROM attachment WHERE org_id = :o AND record_guid = :r AND is_deleted = FALSE "
                        + "ORDER BY is_primary DESC, uploaded_at, attachment_id")
                .param("o", orgId)
                .param("r", recordGuid)
                .query(MAPPER)
                .list();
    }

    public void markDeleted(int orgId, UUID id) {
        jdbc.sql("UPDATE attachment SET is_deleted = TRUE, deleted_at = NOW(), is_primary = FALSE "
                        + "WHERE org_id = :o AND attachment_id = :id")
                .param("o", orgId)
                .param("id", id)
                .update();
    }

    public void setPrimary(int orgId, UUID recordGuid, UUID id) {
        jdbc.sql("UPDATE attachment SET is_primary = FALSE WHERE org_id = :o AND record_guid = :r")
                .param("o", orgId)
                .param("r", recordGuid)
                .update();
        jdbc.sql("UPDATE attachment SET is_primary = TRUE WHERE org_id = :o AND attachment_id = :id")
                .param("o", orgId)
                .param("id", id)
                .update();
    }
}
