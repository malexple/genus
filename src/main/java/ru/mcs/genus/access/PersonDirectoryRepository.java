package ru.mcs.genus.access;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Repository
public class PersonDirectoryRepository {

    private static final int CHUNK = 1000;

    private final JdbcClient jdbc;

    public PersonDirectoryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Map<UUID, String> names(int orgId, int objId, List<UUID> guids) {
        Map<UUID, String> result = new HashMap<>();
        for (int from = 0; from < guids.size(); from += CHUNK) {
            List<UUID> part = new ArrayList<>(guids.subList(from, Math.min(from + CHUNK, guids.size())));
            jdbc.sql("SELECT guid, name FROM mt_data WHERE org_id = :o AND obj_id = :obj "
                            + "AND is_deleted = FALSE AND guid IN (:ids)")
                    .param("o", orgId)
                    .param("obj", objId)
                    .param("ids", part)
                    .query((rs, i) -> {
                        result.put(rs.getObject("guid", UUID.class), rs.getString("name"));
                        return 0;
                    })
                    .list();
        }
        return result;
    }
}
