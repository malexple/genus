package ru.mcs.genus.security;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.util.Optional;
import java.util.UUID;

@Repository
public class TreeRepository {

    private final JdbcClient jdbc;

    public TreeRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public int insertTree(int orgId, String name, UUID createdBy) {
        return jdbc.sql("INSERT INTO family_tree (org_id, tree_name, created_by) VALUES (:o, :n, :c) RETURNING tree_id")
                .param("o", orgId)
                .param("n", name)
                .param("c", createdBy, Types.OTHER)
                .query(Integer.class)
                .single();
    }

    public void addMember(int treeId, UUID userId, String role) {
        jdbc.sql("INSERT INTO tree_member (tree_id, user_id, role) VALUES (:t, :u, :r) ON CONFLICT DO NOTHING")
                .param("t", treeId)
                .param("u", userId)
                .param("r", role)
                .update();
    }

    public Optional<String> memberRole(int treeId, UUID userId) {
        return jdbc.sql("SELECT role FROM tree_member WHERE tree_id = :t AND user_id = :u")
                .param("t", treeId)
                .param("u", userId)
                .query(String.class)
                .optional();
    }
}
