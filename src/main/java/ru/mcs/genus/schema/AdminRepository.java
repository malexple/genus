package ru.mcs.genus.schema;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public class AdminRepository {

    private final JdbcClient jdbc;

    public AdminRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean isAdmin(UUID userId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM app_user WHERE user_id = :u AND is_admin AND is_active)")
                .param("u", userId)
                .query(Boolean.class)
                .single();
    }

    public void setAdmin(UUID userId, boolean admin) {
        jdbc.sql("UPDATE app_user SET is_admin = :a, modified_at = NOW() WHERE user_id = :u")
                .param("a", admin)
                .param("u", userId)
                .update();
    }
}
