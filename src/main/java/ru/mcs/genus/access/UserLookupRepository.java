package ru.mcs.genus.access;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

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
}
