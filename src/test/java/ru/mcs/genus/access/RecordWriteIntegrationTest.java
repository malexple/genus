package ru.mcs.genus.access;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ru.mcs.genus.pivot.service.RecordService;
import ru.mcs.genus.security.TreeRepository;

import java.sql.Types;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@Testcontainers
class RecordWriteIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired
    RecordService records;
    @Autowired
    RecordWriteService writer;
    @Autowired
    VisibilityService visibility;
    @Autowired
    AccessGrantService grants;
    @Autowired
    TreeRepository trees;
    @Autowired
    JdbcClient jdbc;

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

    private UUID member(UUID personGuid, String role) {
        UUID id = jdbc.sql("INSERT INTO app_user (org_id, email, display_name, person_guid) "
                        + "VALUES (1, :e, :e, :p) RETURNING user_id")
                .param("e", UUID.randomUUID() + "@x")
                .param("p", personGuid, Types.OTHER)
                .query(UUID.class)
                .single();
        int tree = trees.insertTree(1, "T-" + UUID.randomUUID(), id);
        trees.addMember(tree, id, role);
        return id;
    }

    private Map<String, String> fact(UUID person) {
        return Map.of("Person", person.toString(), "FactType", "Residence");
    }

    private Map<String, String> parentChildValues(UUID parent, UUID child) {
        return Map.of("Person1", parent.toString(), "Person2", child.toString(),
                "RelType", "ParentChild", "Kinship", "Biological", "IsBlood", "true");
    }

    @Test
    void viewerCannotWrite() {
        UUID u = person("U");
        UUID viewer = member(u, "VIEWER");
        assertThrows(AccessException.class, () -> writer.create(1, viewer, "Fact", null, "f", fact(u)));
    }

    @Test
    void editorWritesOnlyToFullyVisiblePersons() {
        UUID g = person("G"), f = person("F"), u = person("U"), uncle = person("Uncle");
        UUID c = person("C"), cm = person("CM"), cmf = person("CMF");
        parentChild(g, f);
        parentChild(f, u);
        parentChild(g, uncle);
        parentChild(uncle, c);
        parentChild(cm, c);
        parentChild(cmf, cm);
        UUID editor = member(u, "EDITOR");

        writer.create(1, editor, "Fact", null, "own", fact(u));
        assertThrows(AccessException.class, () -> writer.create(1, editor, "Fact", null, "hidden", fact(cmf)));
        assertThrows(AccessException.class, () -> writer.create(1, editor, "Fact", null, "limited", fact(cm)));

        assertThrows(AccessException.class, () -> writer.update(1, editor, cm, "x", Map.of()));
        assertThrows(AccessException.class, () -> writer.update(1, editor, cmf, "x", Map.of()));
        writer.update(1, editor, u, "U renamed", Map.of("PrimaryName", "U renamed"));
    }

    @Test
    void relationshipThatExposesHiddenBranchIsRejected() {
        UUID g = person("G"), f = person("F"), u = person("U");
        UUID cmff = person("CMFF"), cmf = person("CMF");
        parentChild(g, f);
        parentChild(f, u);
        parentChild(cmff, cmf);

        UUID editor = member(u, "EDITOR");
        UUID owner = member(cmf, "VIEWER");
        AccessGrant req = grants.request(1, editor, cmf, GrantScope.SUBTREE, owner, "research", null);
        grants.decide(1, req.grantId(), owner, true);
        assertEquals(AccessLevel.FULL, visibility.visibility(1, editor).get(cmf));
        assertNotEquals(AccessLevel.FULL, visibility.visibility(1, editor).get(cmff));

        assertThrows(AccessException.class,
                () -> writer.create(1, editor, "Relationship", null, "x", parentChildValues(cmf, u)));
        assertNotEquals(AccessLevel.FULL, visibility.visibility(1, editor).get(cmff));
    }

    @Test
    void authoredPersonBecomesVisibleAndLinkable() {
        UUID f = person("F"), u = person("U");
        parentChild(f, u);
        UUID editor = member(u, "EDITOR");

        UUID x = writer.create(1, editor, "Person", null, "X", Map.of("PrimaryName", "X")).getGuid();
        assertEquals(AccessLevel.FULL, visibility.visibility(1, editor).get(x));

        writer.create(1, editor, "Name", null, "n", Map.of("Person", x.toString(), "FullText", "X Full"));
        writer.create(1, editor, "Relationship", null, "x", parentChildValues(f, x));
    }

    @Test
    void personDeleteRulesAndRelationshipCascade() {
        UUID f = person("F"), u = person("U");
        parentChild(f, u);
        UUID author = member(u, "EDITOR");
        UUID otherEditor = member(u, "EDITOR");

        UUID x = writer.create(1, author, "Person", null, "X", Map.of("PrimaryName", "X")).getGuid();
        writer.create(1, author, "Relationship", null, "x", parentChildValues(f, x));

        assertThrows(AccessException.class, () -> writer.delete(1, otherEditor, x));
        writer.delete(1, author, x);
        assertFalse(visibility.visibility(1, author).containsKey(x));
        assertFalse(visibility.visibility(1, otherEditor).containsKey(x));
    }
}
