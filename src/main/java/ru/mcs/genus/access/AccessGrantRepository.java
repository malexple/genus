package ru.mcs.genus.access;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class AccessGrantRepository {

    private static final RowMapper<AccessGrant> MAPPER = (rs, i) -> new AccessGrant(
            rs.getObject("grant_id", UUID.class),
            rs.getInt("org_id"),
            rs.getObject("grantee_user_id", UUID.class),
            rs.getObject("root_person_guid", UUID.class),
            GrantScope.valueOf(rs.getString("scope")),
            GrantStatus.valueOf(rs.getString("status")),
            rs.getObject("addressed_user_id", UUID.class),
            rs.getObject("decided_by", UUID.class),
            rs.getString("reason"),
            rs.getObject("expires_at", OffsetDateTime.class));

    private final JdbcClient jdbc;

    public AccessGrantRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public AccessGrant insert(int orgId, UUID grantee, UUID rootPerson, GrantScope scope,
                              UUID addressed, String reason, OffsetDateTime expiresAt) {
        UUID id = jdbc.sql("INSERT INTO access_grant (org_id, grantee_user_id, root_person_guid, scope, "
                        + "addressed_user_id, reason, expires_at) "
                        + "VALUES (:o, :g, :r, :s, :a, :reason, :exp) RETURNING grant_id")
                .param("o", orgId)
                .param("g", grantee)
                .param("r", rootPerson)
                .param("s", scope.name())
                .param("a", addressed)
                .param("reason", reason, Types.VARCHAR)
                .param("exp", expiresAt, Types.TIMESTAMP_WITH_TIMEZONE)
                .query(UUID.class)
                .single();
        return find(orgId, id).orElseThrow();
    }

    public Optional<AccessGrant> find(int orgId, UUID grantId) {
        return jdbc.sql("SELECT * FROM access_grant WHERE org_id = :o AND grant_id = :g")
                .param("o", orgId)
                .param("g", grantId)
                .query(MAPPER)
                .optional();
    }

    public void setStatus(int orgId, UUID grantId, GrantStatus status, UUID decidedBy) {
        jdbc.sql("UPDATE access_grant SET status = :s, decided_by = :d, decided_at = NOW() "
                        + "WHERE org_id = :o AND grant_id = :g")
                .param("s", status.name())
                .param("d", decidedBy, Types.OTHER)
                .param("o", orgId)
                .param("g", grantId)
                .update();
    }

    public List<AccessGrant> activeFor(int orgId, UUID granteeUserId) {
        return jdbc.sql("SELECT * FROM access_grant WHERE org_id = :o AND grantee_user_id = :u "
                        + "AND status = 'APPROVED' AND (expires_at IS NULL OR expires_at > NOW())")
                .param("o", orgId)
                .param("u", granteeUserId)
                .query(MAPPER)
                .list();
    }

    public List<AccessGrant> pendingFor(int orgId, UUID addressedUserId) {
        return jdbc.sql("SELECT * FROM access_grant WHERE org_id = :o AND addressed_user_id = :u "
                        + "AND status = 'PENDING' ORDER BY created_at")
                .param("o", orgId)
                .param("u", addressedUserId)
                .query(MAPPER)
                .list();
    }
}
