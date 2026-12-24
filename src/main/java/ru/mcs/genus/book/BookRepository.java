package ru.mcs.genus.book;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public class BookRepository {

    /** relType в нижнем регистре, как в индексе: parentchild или couple. */
    public record Edge(UUID person1, UUID person2, String relType) {
    }

    private final JdbcClient jdbc;

    public BookRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Edge> edgesOf(int orgId, Collection<UUID> persons) {
        if (persons.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT person1_guid, person2_guid, rel_type FROM rel_edge WHERE org_id = :o "
                        + "AND (person1_guid IN (:p) OR person2_guid IN (:p))")
                .param("o", orgId)
                .param("p", List.copyOf(persons))
                .query((rs, i) -> new Edge(rs.getObject("person1_guid", UUID.class),
                        rs.getObject("person2_guid", UUID.class), rs.getString("rel_type")))
                .list();
    }
}
