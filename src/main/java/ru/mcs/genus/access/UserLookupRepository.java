package ru.mcs.genus.access;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class UserLookupRepository {

    private final JdbcClient jdbc;

    public UserLookupRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<UUID> personGuid(int orgId, UUID userId) {
        return jdbc.sql("SELECT person_guid FROM app_user WHERE org_id = :o AND user_id = :u")
                .param("o", orgId)
                .param("u", userId)
                .query((rs, i) -> rs.getObject("person_guid", UUID.class))
                .optional();
    }

    /** Персоны, созданные пользователем: автор видит то, что внёс. */
    public List<UUID> authoredPersons(int orgId, UUID userId) {
        return jdbc.sql("SELECT d.guid FROM mt_data d "
                        + "JOIN mt_objects o ON o.org_id = d.org_id AND o.obj_id = d.obj_id AND o.obj_name = 'Person' "
                        + "WHERE d.org_id = :o AND d.created_by = :u AND d.is_deleted = FALSE")
                .param("o", orgId)
                .param("u", userId)
                .query(UUID.class)
                .list();
    }

    public boolean hasTreeRole(UUID userId, Collection<String> roles) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM tree_member WHERE user_id = :u AND role IN (:r))")
                .param("u", userId)
                .param("r", roles)
                .query(Boolean.class)
                .single();
    }
}
