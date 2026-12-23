package ru.mcs.genus.pivot;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ru.mcs.genus.pivot.model.MtRecord;
import ru.mcs.genus.pivot.model.PivotException;
import ru.mcs.genus.pivot.service.RecordService;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Testcontainers
class GenealogyIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired
    RecordService records;

    @Autowired
    JdbcClient jdbc;

    @Test
    void seedCreatesGenealogyObjects() {
        Integer objects = jdbc.sql("SELECT count(*) FROM mt_objects WHERE org_id = 1 AND is_custom = FALSE")
                .query(Integer.class).single();
        assertEquals(11, objects);
    }

    @Test
    void personNameAndParentChildRelationship() {
        MtRecord father = records.create(1, "Person", null, "Ivan Petrov",
                Map.of("PrimaryName", "Иван Петров", "Gender", "Male"), null);
        MtRecord son = records.create(1, "Person", null, "Petr Petrov",
                Map.of("PrimaryName", "Пётр Петров", "Gender", "Male"), null);

        records.create(1, "Name", null, "Иван Петров", Map.of(
                "Person", father.getGuid().toString(),
                "NameType", "BirthName",
                "FullText", "Иван Петрович Петров",
                "Surname", "Петров",
                "IsPreferred", "true"), null);

        MtRecord rel = records.create(1, "Relationship", null, "parent-child", Map.of(
                "Person1", father.getGuid().toString(),
                "Person2", son.getGuid().toString(),
                "RelType", "ParentChild",
                "Kinship", "Biological",
                "IsBlood", "true"), null);

        Integer indexRows = jdbc.sql("SELECT count(*) FROM mt_indexes WHERE guid = :g")
                .param("g", rel.getGuid()).query(Integer.class).single();
        assertTrue(indexRows >= 5, "index rows: " + indexRows);
    }

    @Test
    void unknownPicklistValueIsRejected() {
        assertThrows(PivotException.class, () -> records.create(1, "Person", null, "X",
                Map.of("PrimaryName", "X", "Gender", "Robot"), null));
    }

    @Test
    void geopointAndMultiplePlacesIndexed() {
        MtRecord place = records.create(1, "PlaceDescription", null, "Калуга", Map.of(
                "Name", "Калуга", "PlaceType", "City", "Location", "54.5293, 36.2754"), null);
        Integer rows = jdbc.sql("SELECT count(*) FROM mt_indexes WHERE guid = :g AND sub_key IN (1, 2)")
                .param("g", place.getGuid()).query(Integer.class).single();
        assertEquals(2, rows);
    }
}
