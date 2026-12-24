package ru.mcs.genus.archive;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public class ImportRepository {

    private final JdbcClient jdbc;

    public ImportRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Учитывает и мягко удалённые записи: первичный ключ всё равно занят. */
    public boolean guidExists(int orgId, UUID guid) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM mt_data WHERE org_id = :o AND guid = :g)")
                .param("o", orgId)
                .param("g", guid)
                .query(Boolean.class)
                .single();
    }
}
