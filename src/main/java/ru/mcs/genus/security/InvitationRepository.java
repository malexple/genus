package ru.mcs.genus.security;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

@Repository
public class InvitationRepository {

    private final JdbcClient jdbc;

    public InvitationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(int treeId, String tokenHash, String role, UUID personGuid, int maxUses,
                       OffsetDateTime expiresAt, UUID createdBy) {
        jdbc.sql("INSERT INTO invitation (tree_id, token_hash, role, person_guid, max_uses, expires_at, created_by) "
                        + "VALUES (:t, :h, :r, :p, :m, :e, :c)")
                .param("t", treeId)
                .param("h", tokenHash)
                .param("r", role)
                .param("p", personGuid, Types.OTHER)
                .param("m", maxUses)
                .param("e", expiresAt, Types.TIMESTAMP_WITH_TIMEZONE)
                .param("c", createdBy, Types.OTHER)
                .update();
    }

    public Optional<InvitationInfo> peek(String tokenHash) {
        return jdbc.sql("SELECT i.tree_id, i.role, i.person_guid, t.tree_name FROM invitation i "
                        + "JOIN family_tree t ON t.tree_id = i.tree_id "
                        + "WHERE i.token_hash = :h AND i.revoked_at IS NULL AND i.expires_at > NOW() "
                        + "AND i.used_count < i.max_uses")
                .param("h", tokenHash)
                .query((rs, i) -> new InvitationInfo(rs.getInt("tree_id"), rs.getString("role"),
                        rs.getObject("person_guid", UUID.class), rs.getString("tree_name")))
                .optional();
    }

    /** Атомарно занимает одно использование приглашения. */
    public Optional<InvitationInfo> consume(String tokenHash) {
        return jdbc.sql("UPDATE invitation SET used_count = used_count + 1 "
                        + "WHERE token_hash = :h AND revoked_at IS NULL AND expires_at > NOW() "
                        + "AND used_count < max_uses RETURNING tree_id, role, person_guid")
                .param("h", tokenHash)
                .query((rs, i) -> new InvitationInfo(rs.getInt("tree_id"), rs.getString("role"),
                        rs.getObject("person_guid", UUID.class), null))
                .optional();
    }
}
