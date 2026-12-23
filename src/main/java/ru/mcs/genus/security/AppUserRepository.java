package ru.mcs.genus.security;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Repository
public class AppUserRepository {

    private static final RowMapper<GenusUserDetails> MAPPER = (rs, i) -> new GenusUserDetails(
            rs.getObject("user_id", UUID.class),
            rs.getInt("org_id"),
            rs.getString("email"),
            rs.getString("display_name"),
            rs.getString("password_hash"),
            rs.getBoolean("is_active"),
            rs.getBoolean("totp_enabled"),
            rs.getString("totp_secret"),
            rs.getObject("person_guid", UUID.class));

    private final JdbcClient jdbc;

    public AppUserRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<GenusUserDetails> findByEmail(int orgId, String email) {
        return jdbc.sql("SELECT * FROM app_user WHERE org_id = :o AND lower(email) = :e")
                .param("o", orgId)
                .param("e", email.toLowerCase(Locale.ROOT))
                .query(MAPPER)
                .optional();
    }

    public Optional<GenusUserDetails> findById(int orgId, UUID userId) {
        return jdbc.sql("SELECT * FROM app_user WHERE org_id = :o AND user_id = :u")
                .param("o", orgId)
                .param("u", userId)
                .query(MAPPER)
                .optional();
    }

    public UUID insert(int orgId, String email, String displayName, String passwordHash) {
        return jdbc.sql("INSERT INTO app_user (org_id, email, display_name, password_hash) "
                        + "VALUES (:o, :e, :n, :p) RETURNING user_id")
                .param("o", orgId)
                .param("e", email.toLowerCase(Locale.ROOT))
                .param("n", displayName, Types.VARCHAR)
                .param("p", passwordHash)
                .query(UUID.class)
                .single();
    }

    public long count(int orgId) {
        return jdbc.sql("SELECT count(*) FROM app_user WHERE org_id = :o")
                .param("o", orgId)
                .query(Long.class)
                .single();
    }

    public void setTotpSecret(UUID userId, String secret) {
        jdbc.sql("UPDATE app_user SET totp_secret = :s, totp_enabled = FALSE, modified_at = NOW() WHERE user_id = :u")
                .param("s", secret, Types.VARCHAR)
                .param("u", userId)
                .update();
    }

    public void setTotpEnabled(UUID userId, boolean enabled) {
        jdbc.sql("UPDATE app_user SET totp_enabled = :e, modified_at = NOW() WHERE user_id = :u")
                .param("e", enabled)
                .param("u", userId)
                .update();
        if (!enabled) {
            setTotpSecret(userId, null);
        }
    }

    public void setPersonGuid(int orgId, UUID userId, UUID personGuid) {
        jdbc.sql("UPDATE app_user SET person_guid = :p, modified_at = NOW() WHERE org_id = :o AND user_id = :u")
                .param("p", personGuid, Types.OTHER)
                .param("o", orgId)
                .param("u", userId)
                .update();
    }
}
