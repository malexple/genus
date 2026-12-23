package ru.mcs.genus.layout;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ru.mcs.genus.access.AccessException;
import ru.mcs.genus.layout.LayoutDto.Definition;
import ru.mcs.genus.layout.LayoutDto.RelatedList;
import ru.mcs.genus.layout.LayoutDto.Section;
import ru.mcs.genus.layout.RecordPageService.RecordPage;
import ru.mcs.genus.layout.RecordPageService.RelatedView;
import ru.mcs.genus.pivot.model.PivotException;
import ru.mcs.genus.pivot.repo.RecordTypeRepository.RecordTypeRow;
import ru.mcs.genus.pivot.service.RecordService;
import ru.mcs.genus.schema.AdminRepository;
import ru.mcs.genus.schema.RecordTypeService;
import ru.mcs.genus.security.AppUserRepository;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Testcontainers
class LayoutIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired
    RecordService records;
    @Autowired
    RecordTypeService recordTypes;
    @Autowired
    LayoutService layouts;
    @Autowired
    RecordPageService pages;
    @Autowired
    AppUserRepository users;
    @Autowired
    AdminRepository admins;
    @Autowired
    JdbcClient jdbc;

    private UUID admin() {
        UUID id = users.insert(1, UUID.randomUUID() + "@x.org", "A", "hash");
        admins.setAdmin(id, true);
        return id;
    }

    private UUID rec(String object, Map<String, String> values) {
        return records.create(1, object, null, "n", values, null).getGuid();
    }

    private UUID person(String name, String gender) {
        return records.create(1, "Person", null, name, Map.of("PrimaryName", name, "Gender", gender), null).getGuid();
    }

    private UUID parentChild(UUID parent, UUID child) {
        return rec("Relationship", Map.of(
                "Person1", parent.toString(), "Person2", child.toString(),
                "RelType", "ParentChild", "Kinship", "Biological", "IsBlood", "true"));
    }

    private static Definition def(String title, String... fields) {
        return new Definition(List.of(new Section(title, 2, List.of(fields))), List.of());
    }

    @Test
    void recordTypeRestrictsPicklistValuesAndDefaultIsApplied() {
        UUID admin = admin();
        UUID u = person("U", "Male");
        RecordTypeRow military = recordTypes.create(1, admin, "Fact", "Military", "Военные", false);
        recordTypes.setAllowedValues(1, admin, "Fact", "Military", "FactType", List.of("MilitaryService", "Award"));

        records.create(1, "Fact", military.rtId(), "ok", Map.of("Person", u.toString(), "FactType", "Award"), null);
        assertThrows(PivotException.class, () -> records.create(1, "Fact", military.rtId(), "bad",
                Map.of("Person", u.toString(), "FactType", "Residence"), null));
        assertThrows(PivotException.class, () -> recordTypes.setAllowedValues(1, admin, "Fact", "Military",
                "FactType", List.of("NoSuchValue")));
        records.create(1, "Fact", null, "free", Map.of("Person", u.toString(), "FactType", "Residence"), null);

        RecordTypeRow general = recordTypes.create(1, admin, "Event", "General", "Общее", true);
        UUID ev = records.create(1, "Event", null, "e", Map.of("EventType", "Birth"), null).getGuid();
        Integer rt = jdbc.sql("SELECT rt_id FROM mt_data WHERE guid = :g").param("g", ev).query(Integer.class).single();
        assertEquals(general.rtId(), rt);
    }

    @Test
    void layoutResolutionPrefersRecordTypeThenRoleThenDefault() {
        UUID admin = admin();
        RecordTypeRow military = recordTypes.create(1, admin, "Event", "Mil", "Военное", false);
        layouts.save(1, admin, "Event", "EvDefault", "d", def("Общее", "EventType", "Title"));
        layouts.save(1, admin, "Event", "EvMil", "m", def("Военное", "EventType", "Description"));
        layouts.save(1, admin, "Event", "EvViewer", "v", def("Просмотр", "EventType"));
        layouts.assign(1, admin, "Event", "EvDefault", null, null);
        layouts.assign(1, admin, "Event", "EvMil", "Mil", null);
        layouts.assign(1, admin, "Event", "EvViewer", null, "VIEWER");

        assertEquals("Общее", layouts.resolve(1, "Event", null, "EDITOR").sections().get(0).title());
        assertEquals("Военное", layouts.resolve(1, "Event", military.rtId(), "EDITOR").sections().get(0).title());
        assertEquals("Просмотр", layouts.resolve(1, "Event", null, "VIEWER").sections().get(0).title());
        assertEquals("Военное", layouts.resolve(1, "Event", military.rtId(), "VIEWER").sections().get(0).title());

        layouts.assign(1, admin, "Event", "EvViewer", null, "VIEWER");
        assertEquals(3, layouts.assignments(1, admin, "Event").size());
    }

    @Test
    void layoutValidationAndAutoDefault() {
        UUID admin = admin();
        assertThrows(PivotException.class, () -> layouts.save(1, admin, "Event", "Bad", "b", def("X", "NoSuchField")));
        assertThrows(PivotException.class, () -> layouts.save(1, admin, "Event", "Dup", "b", new Definition(List.of(
                new Section("A", 2, List.of("EventType")), new Section("B", 2, List.of("EventType"))), List.of())));
        assertThrows(PivotException.class, () -> layouts.save(1, admin, "Event", "BadRel", "b", new Definition(
                List.of(new Section("A", 2, List.of("EventType"))),
                List.of(new RelatedList("Name", "Person", "Имена", List.of("FullText"))))));
        assertThrows(AccessException.class, () -> layouts.save(1, UUID.randomUUID(), "Event", "X", "x", def("A", "EventType")));

        Definition auto = layouts.resolve(1, "Agent", null, "VIEWER");
        assertEquals(8, auto.sections().get(0).fields().size());
    }

    @Test
    void personPageFollowsLayoutAndVisibility() {
        UUID g = person("G", "Male"), f = person("F", "Male"), u = person("U", "Male"), uncle = person("Uncle", "Male");
        UUID c = person("C", "Male"), cm = person("CM", "Female"), cmf = person("CMF", "Male");
        parentChild(g, f);
        parentChild(f, u);
        parentChild(g, uncle);
        parentChild(uncle, c);
        parentChild(cm, c);
        parentChild(cmf, cm);
        rec("Fact", Map.of("Person", u.toString(), "FactType", "Residence"));
        rec("Fact", Map.of("Person", cmf.toString(), "FactType", "Residence"));
        rec("Name", Map.of("Person", u.toString(), "FullText", "Ю Ю Ю"));

        UUID me = users.insert(1, UUID.randomUUID() + "@x.org", "Me", "hash");
        users.setPersonGuid(1, me, u);

        RecordPage page = pages.build(1, me, u, "ru").orElseThrow();
        assertFalse(page.limited());
        String gender = page.sections().stream().flatMap(s -> s.items().stream())
                .filter(i -> i.label().equals("Пол")).findFirst().orElseThrow().value().text();
        assertEquals("Мужской", gender);
        RelatedView facts = page.related().stream().filter(r -> r.title().equals("Факты")).findFirst().orElseThrow();
        assertEquals(1, facts.rows().size());
        assertEquals("Проживание", facts.rows().get(0).get(0).text());
        RelatedView parents = page.related().stream().filter(r -> r.title().equals("Родители")).findFirst().orElseThrow();
        assertEquals(1, parents.rows().size());
        assertEquals("F", parents.rows().get(0).get(0).text());

        RecordPage limited = pages.build(1, me, cm, "ru").orElseThrow();
        assertTrue(limited.limited());
        assertEquals(1, limited.sections().stream().mapToInt(s -> s.items().size()).sum());
        assertTrue(limited.related().isEmpty());

        assertTrue(pages.build(1, me, cmf, "ru").isEmpty());
    }
}
