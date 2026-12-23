package ru.mcs.genus.access;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ru.mcs.genus.access.RecordVisibilityService.ReadContext;
import ru.mcs.genus.pivot.service.RecordService;

import java.sql.Types;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Testcontainers
class RecordVisibilityIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired
    RecordService records;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    RecordVisibilityService recordVisibility;

    private UUID rec(String object, Map<String, String> values) {
        return records.create(1, object, null, "n", values, null).getGuid();
    }

    private UUID person(String name) {
        return rec("Person", Map.of("PrimaryName", name));
    }

    private UUID parentChild(UUID parent, UUID child) {
        return rec("Relationship", Map.of(
                "Person1", parent.toString(), "Person2", child.toString(),
                "RelType", "ParentChild", "Kinship", "Biological", "IsBlood", "true"));
    }

    private UUID user(UUID personGuid) {
        return jdbc.sql("INSERT INTO app_user (org_id, email, display_name, person_guid) "
                        + "VALUES (1, :e, :e, :p) RETURNING user_id")
                .param("e", UUID.randomUUID() + "@x")
                .param("p", personGuid, Types.OTHER)
                .query(UUID.class)
                .single();
    }

    @Test
    void sourcesDocumentsAndRelatedRecordsFollowPersonVisibility() {
        UUID g = person("G"), f = person("F"), u = person("U"), uncle = person("Uncle");
        UUID c = person("C"), cm = person("CM"), cmf = person("CMF");
        parentChild(g, f);
        parentChild(f, u);
        parentChild(g, uncle);
        parentChild(uncle, c);
        UUID relCmC = parentChild(cm, c);
        parentChild(cmf, cm);

        UUID me = user(u);
        UUID other = user(person("Other"));

        UUID factU = rec("Fact", Map.of("Person", u.toString(), "FactType", "Residence"));
        UUID factCmf = rec("Fact", Map.of("Person", cmf.toString(), "FactType", "Residence"));
        UUID nameCmf = rec("Name", Map.of("Person", cmf.toString(), "FullText", "X"));

        UUID s1 = rec("SourceDescription", Map.of("Title", "S1"));
        UUID s2 = rec("SourceDescription", Map.of("Title", "S2"));
        rec("SourceReference", Map.of("Source", s1.toString(), "SubjectGuid", factU.toString()));
        rec("SourceReference", Map.of("Source", s2.toString(), "SubjectGuid", factCmf.toString()));
        UUID orphan = records.create(1, "SourceDescription", null, "S3", Map.of("Title", "S3"), me).getGuid();

        UUID doc1 = rec("Document", Map.of("Title", "D1", "SubjectGuid", u.toString()));
        UUID doc2 = rec("Document", Map.of("Title", "D2", "SubjectGuid", cmf.toString()));

        UUID ev1 = rec("Event", Map.of("EventType", "Birth"));
        rec("EventRole", Map.of("Event", ev1.toString(), "Person", u.toString(), "Role", "Principal"));
        UUID ev2 = rec("Event", Map.of("EventType", "Birth"));
        rec("EventRole", Map.of("Event", ev2.toString(), "Person", cmf.toString(), "Role", "Principal"));

        UUID place = rec("PlaceDescription", Map.of("Name", "Калуга"));

        ReadContext ctx = recordVisibility.open(1, me);
        assertTrue(ctx.canRead(u));
        assertTrue(ctx.canRead(cm));
        assertFalse(ctx.canRead(cmf));
        assertTrue(ctx.canRead(factU));
        assertFalse(ctx.canRead(factCmf));
        assertFalse(ctx.canRead(nameCmf));
        assertTrue(ctx.canRead(s1));
        assertFalse(ctx.canRead(s2));
        assertTrue(ctx.canRead(orphan));
        assertTrue(ctx.canRead(doc1));
        assertFalse(ctx.canRead(doc2));
        assertTrue(ctx.canRead(ev1));
        assertFalse(ctx.canRead(ev2));
        assertTrue(ctx.canRead(relCmC));
        assertTrue(ctx.canRead(place));

        ReadContext otherCtx = recordVisibility.open(1, other);
        assertFalse(otherCtx.canRead(orphan));
        assertFalse(otherCtx.canRead(s1));
        assertFalse(otherCtx.canRead(doc1));
    }
}
