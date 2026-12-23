package ru.mcs.genus.schema;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ru.mcs.genus.access.AccessException;
import ru.mcs.genus.pivot.model.FieldType;
import ru.mcs.genus.pivot.model.PivotException;
import ru.mcs.genus.pivot.service.RecordService;
import ru.mcs.genus.schema.SchemaDto.FieldInfo;
import ru.mcs.genus.schema.SchemaDto.FieldRequest;
import ru.mcs.genus.schema.SchemaDto.FieldUpdate;
import ru.mcs.genus.schema.SchemaDto.ValueDef;
import ru.mcs.genus.security.AppUserRepository;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Testcontainers
class SchemaIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired
    SchemaService schema;
    @Autowired
    AdminRepository admins;
    @Autowired
    AppUserRepository users;
    @Autowired
    RecordService records;
    @Autowired
    JdbcClient jdbc;

    private UUID newUser(boolean admin) {
        UUID id = users.insert(1, UUID.randomUUID() + "@x.org", "U", "hash");
        admins.setAdmin(id, admin);
        return id;
    }

    private static FieldRequest field(String name, FieldType type, boolean indexed, boolean required) {
        return new FieldRequest(name, name, type, required, indexed, false, null, null, null, null, null);
    }

    @Test
    void onlyAdminChangesSchema() {
        UUID plain = newUser(false);
        assertThrows(AccessException.class, () -> schema.createObject(1, plain, "Nope", "Нет", null, null));
        assertThrows(AccessException.class, () -> schema.listObjects(1, plain));
    }

    @Test
    void adminBuildsCustomObjectWithPickListsAndLookup() {
        UUID admin = newUser(true);
        schema.createObject(1, admin, "Artifact", "Артефакт", "Артефакты", "Предмет семейного архива");
        schema.addField(1, admin, "Artifact", field("Title", FieldType.TEXT, true, true));
        schema.addField(1, admin, "Artifact", new FieldRequest("Tags", "Теги", FieldType.MULTIPICKLIST, false, true,
                false, null, null, null, List.of("медаль", "письмо", "фото"), "Метки"));
        schema.addField(1, admin, "Artifact", new FieldRequest("Lang", "Язык", FieldType.PICKLIST, false, false,
                false, null, null, "Language", null, null));
        schema.addField(1, admin, "Artifact", new FieldRequest("Owner", "Владелец", FieldType.LOOKUP, false, true,
                false, null, "Person", null, null, null));
        schema.addField(1, admin, "Artifact", field("Where", FieldType.GEOPOINT, true, false));

        assertThrows(PivotException.class, () -> schema.addField(1, admin, "Artifact",
                field("Title", FieldType.TEXT, false, false)));
        assertThrows(PivotException.class, () -> schema.addField(1, admin, "Artifact",
                new FieldRequest("Bad", "Bad", FieldType.PICKLIST, false, false, false, null, null, null,
                        List.of("a;b"), null)));
        assertThrows(PivotException.class, () -> schema.addField(1, admin, "Artifact",
                new FieldRequest("NoVals", "x", FieldType.PICKLIST, false, false, false, null, null, null, null, null)));

        var detail = schema.getObject(1, admin, "Artifact");
        assertEquals(5, detail.fields().size());
        assertEquals(List.of("медаль", "письмо", "фото"),
                detail.fields().get(1).values().stream().map(SchemaDto.PickValue::apiName).toList());
        assertEquals("Language", detail.fields().get(2).globalValueSet());
        assertEquals("Person", detail.fields().get(3).referenceObject());

        records.create(1, "Artifact", null, "Медаль деда", Map.of(
                "Title", "Медаль", "Tags", "медаль;фото", "Lang", "ru", "Where", "54.5293,36.2754"), null);
        Integer tagRows = jdbc.sql("SELECT count(*) FROM mt_indexes i JOIN mt_fields f ON f.org_id = i.org_id "
                        + "AND f.obj_id = i.obj_id AND f.field_num = i.field_num AND f.field_name = 'Tags' "
                        + "JOIN mt_objects o ON o.obj_id = f.obj_id AND o.obj_name = 'Artifact'")
                .query(Integer.class).single();
        assertEquals(2, tagRows);
    }

    @Test
    void standardFieldsAreProtectedAndCustomIndexCanBeBackfilled() {
        UUID admin = newUser(true);
        assertThrows(PivotException.class, () -> schema.updateField(1, admin, "Person", "PrimaryName",
                new FieldUpdate(null, null, false, null, null)));
        FieldInfo renamed = schema.updateField(1, admin, "Person", "PrimaryName",
                new FieldUpdate("Имя персоны", "Как принято в семье", null, null, null));
        assertEquals("Имя персоны", renamed.label());

        schema.createObject(1, admin, "Memo", "Заметка", null, null);
        schema.addField(1, admin, "Memo", field("Topic", FieldType.TEXT, false, false));
        UUID rec = records.create(1, "Memo", null, "m", Map.of("Topic", "Крещение"), null).getGuid();
        Integer before = jdbc.sql("SELECT count(*) FROM mt_indexes WHERE guid = :g").param("g", rec)
                .query(Integer.class).single();
        assertEquals(0, before);

        schema.updateField(1, admin, "Memo", "Topic", new FieldUpdate(null, null, null, null, true));
        Integer after = jdbc.sql("SELECT count(*) FROM mt_indexes WHERE guid = :g").param("g", rec)
                .query(Integer.class).single();
        assertEquals(1, after);

        schema.updateField(1, admin, "Memo", "Topic", new FieldUpdate(null, null, null, null, false));
        Integer removed = jdbc.sql("SELECT count(*) FROM mt_indexes WHERE guid = :g").param("g", rec)
                .query(Integer.class).single();
        assertEquals(0, removed);
    }

    @Test
    void globalValueSetsAndTranslations() {
        UUID admin = newUser(true);
        schema.createGlobalValueSet(1, admin, "Rank", "Звание", List.of(
                new ValueDef("Private", Map.of("ru", "Рядовой", "en", "Private")),
                new ValueDef("Sergeant", Map.of("ru", "Сержант"))));
        schema.addGlobalValue(1, admin, "Rank", new ValueDef("Captain", Map.of("ru", "Капитан")));
        assertThrows(PivotException.class,
                () -> schema.addGlobalValue(1, admin, "Rank", new ValueDef("Captain", Map.of())));
        assertTrue(schema.listGlobalValueSets(1, admin).stream()
                .anyMatch(s -> s.name().equals("Rank") && s.valueCount() == 3));

        schema.translateObject(1, admin, "Person", "en", "Person", "Persons");
        schema.translateField(1, admin, "Person", "Gender", "en", "Gender");
        assertThrows(PivotException.class, () -> schema.translateObject(1, admin, "Person", "english", "x", null));
    }
}
