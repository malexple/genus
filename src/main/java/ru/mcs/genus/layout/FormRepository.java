package ru.mcs.genus.layout;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.AbstractMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Repository
public class FormRepository {

    private final JdbcClient jdbc;

    public FormRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Имена записей объекта для выпадающих списков выбора связанной записи. */
    public List<Map.Entry<UUID, String>> listNames(int orgId, int objId, int limit) {
        return jdbc.sql("SELECT guid, name FROM mt_data WHERE org_id = :o AND obj_id = :obj AND is_deleted = FALSE "
                        + "ORDER BY lower(name), guid LIMIT :lim")
                .param("o", orgId)
                .param("obj", objId)
                .param("lim", limit)
                .query((rs, i) -> (Map.Entry<UUID, String>) new AbstractMap.SimpleEntry<>(
                        rs.getObject("guid", UUID.class), rs.getString("name")))
                .list();
    }
}
