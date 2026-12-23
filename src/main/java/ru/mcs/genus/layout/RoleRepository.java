package ru.mcs.genus.layout;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public class RoleRepository {

    private final JdbcClient jdbc;

    public RoleRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Наивысшая роль пользователя среди архивов; без членства считается VIEWER. */
    public String highestRole(UUID userId) {
        return jdbc.sql("SELECT role FROM tree_member WHERE user_id = :u "
                        + "ORDER BY CASE role WHEN 'OWNER' THEN 0 WHEN 'EDITOR' THEN 1 ELSE 2 END LIMIT 1")
                .param("u", userId)
                .query(String.class)
                .optional()
                .orElse("VIEWER");
    }
}
