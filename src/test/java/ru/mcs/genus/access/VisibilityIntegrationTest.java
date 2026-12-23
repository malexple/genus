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

import java.sql.Types;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@Testcontainers
class VisibilityIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired
    RecordService records;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    VisibilityService visibility;
    @Autowired
    AccessGrantService grants;

    private UUID person(String name) {
        return records.create(1, "Person", null, name, Map.of("PrimaryName", name), null).getGuid();
    }

    private void parentChild(UUID parent, UUID child) {
        records.create(1, "Relationship", null, "pc", Map.of(
                "Person1", parent.toString(), "Person2", child.toString(),
                "RelType", "ParentChild", "Kinship", "Biological", "IsBlood", "true"), null);
    }

    private void couple(UUID a, UUID b) {
        records.create(1, "Relationship", null, "couple", Map.of(
                "Person1", a.toString(), "Person2", b.toString(),
                "RelType", "Couple", "Kinship", "Marriage", "IsBlood", "false"), null);
    }

    private UUID user(String email, UUID personGuid) {
        return jdbc.sql("INSERT INTO app_user (org_id, email, display_name, person_guid) "
                        + "VALUES (1, :e, :e, :p) RETURNING user_id")
                .param("e", email)
                .param("p", personGuid, Types.OTHER)
                .query(UUID.class)
                .single();
    }

    @Test
    void maternalBranchOfCousinIsHidden() {
        UUID g = person("G"), f = person("F"), u = person("U"), uncle = person("Uncle");
        UUID c = person("C"), cm = person("CM"), cmf = person("CMF");
        parentChild(g, f);
        parentChild(f, u);
        parentChild(g, uncle);
        parentChild(uncle, c);
        parentChild(cm, c);
        parentChild(cmf, cm);

        Map<UUID, AccessLevel> v = visibility.visibility(1, user(UUID.randomUUID() + "@x", u));

        for (UUID p : new UUID[]{u, f, g, uncle, c}) {
            assertEquals(AccessLevel.FULL, v.get(p));
        }
        assertEquals(AccessLevel.LIMITED_PARENT, v.get(cm));
        assertFalse(v.containsKey(cmf));
    }

    @Test
    void commonGreatGrandfatherMakesBranchVisible() {
        UUID gg = person("GG"), g = person("G"), b = person("B"), f = person("F"), u = person("U");
        UUID cm = person("CM"), c = person("C"), uncle = person("Uncle");
        parentChild(gg, g);
        parentChild(gg, b);
        parentChild(g, f);
        parentChild(f, u);
        parentChild(g, uncle);
        parentChild(uncle, c);
        parentChild(b, cm);
        parentChild(cm, c);

        Map<UUID, AccessLevel> v = visibility.visibility(1, user(UUID.randomUUID() + "@x", u));

        assertEquals(AccessLevel.FULL, v.get(cm));
        assertEquals(AccessLevel.FULL, v.get(b));
    }

    @Test
    void partnerIsLimited() {
        UUID f = person("F"), u = person("U"), w = person("W");
        parentChild(f, u);
        couple(u, w);

        Map<UUID, AccessLevel> v = visibility.visibility(1, user(UUID.randomUUID() + "@x", u));

        assertEquals(AccessLevel.LIMITED_PARTNER, v.get(w));
    }

    @Test
    void approvedSubtreeGrantOpensOtherBranch() {
        UUID g = person("G"), f = person("F"), u = person("U"), uncle = person("Uncle");
        UUID c = person("C"), cm = person("CM"), cmf = person("CMF");
        parentChild(g, f);
        parentChild(f, u);
        parentChild(g, uncle);
        parentChild(uncle, c);
        parentChild(cm, c);
        parentChild(cmf, cm);

        UUID me = user(UUID.randomUUID() + "@x", u);
        UUID cousin = user(UUID.randomUUID() + "@x", c);
        UUID stranger = user(UUID.randomUUID() + "@x", person("Stranger"));

        assertThrows(AccessException.class,
                () -> grants.request(1, me, cmf, GrantScope.SUBTREE, stranger, "genealogy", null));

        AccessGrant req = grants.request(1, me, cmf, GrantScope.SUBTREE, cousin, "genealogy", null);
        assertFalse(visibility.visibility(1, me).containsKey(cmf));

        assertThrows(AccessException.class, () -> grants.decide(1, req.grantId(), me, true));
        grants.decide(1, req.grantId(), cousin, true);

        Map<UUID, AccessLevel> v = visibility.visibility(1, me);
        assertEquals(AccessLevel.FULL, v.get(cmf));
        assertEquals(AccessLevel.FULL, v.get(cm));

        grants.revoke(1, req.grantId(), cousin);
        assertFalse(visibility.visibility(1, me).containsKey(cmf));
    }
}
