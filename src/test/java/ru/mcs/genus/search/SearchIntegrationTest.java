package ru.mcs.genus.search;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ru.mcs.genus.access.AccessLevel;
import ru.mcs.genus.pivot.service.RecordService;
import ru.mcs.genus.search.PersonSearchService.Hit;
import ru.mcs.genus.security.AppUserRepository;
import ru.mcs.genus.security.GenusUserDetails;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class SearchIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired
    MockMvc mvc;
    @Autowired
    RecordService records;
    @Autowired
    AppUserRepository users;
    @Autowired
    PersonSearchService search;

    private UUID person(String name) {
        return records.create(1, "Person", null, name, Map.of("PrimaryName", name), null).getGuid();
    }

    private void parentChild(UUID parent, UUID child) {
        records.create(1, "Relationship", null, "pc", Map.of(
                "Person1", parent.toString(), "Person2", child.toString(),
                "RelType", "ParentChild", "Kinship", "Biological", "IsBlood", "true"), null);
    }

    private void nameOf(UUID person, String full) {
        records.create(1, "Name", null, full, Map.of("Person", person.toString(), "FullText", full), null);
    }

    private void birth(UUID person, String date) {
        records.create(1, "Fact", null, "birth", Map.of("Person", person.toString(), "FactType", "Birth",
                "Date", date), null);
    }

    private GenusUserDetails userOf(UUID personGuid) {
        UUID id = users.insert(1, UUID.randomUUID() + "@x.org", "U", "hash");
        users.setPersonGuid(1, id, personGuid);
        return users.findById(1, id).orElseThrow();
    }

    private static List<String> names(List<Hit> hits) {
        return hits.stream().map(Hit::name).toList();
    }

    @Test
    void searchesOnlyAmongVisiblePeopleByNameYoAndBirthYear() throws Exception {
        UUID g = person("Григорий Орлов"), f = person("Фёдор Орлов"), u = person("Пётр Орлов");
        UUID uncle = person("Василий Орлов"), c = person("Сергей Орлов");
        UUID cm = person("Мария Лебедева"), cmf = person("Скрытый Лебедев");
        parentChild(g, f);
        parentChild(f, u);
        parentChild(g, uncle);
        parentChild(uncle, c);
        parentChild(cm, c);
        parentChild(cmf, cm);
        nameOf(f, "Фёдор Григорьевич Орлов");
        nameOf(cmf, "Скрытый Иванович Лебедев");
        birth(g, "1850-03-05");
        birth(f, "1880-07-01");
        birth(u, "1910-01-01");
        birth(cmf, "1855-05-05");

        GenusUserDetails me = userOf(u);

        var orlovs = search.search(1, me.userId(), "орлов", null, null);
        assertEquals(List.of("Василий Орлов", "Григорий Орлов", "Пётр Орлов", "Сергей Орлов", "Фёдор Орлов"),
                names(orlovs.hits()));

        assertEquals(List.of("Фёдор Орлов"), names(search.search(1, me.userId(), "федор", null, null).hits()));
        assertEquals(List.of("Фёдор Орлов"), names(search.search(1, me.userId(), "григорьевич ФЁДОР", null, null).hits()));

        assertEquals(List.of(), search.search(1, me.userId(), "скрытый", null, null).hits());
        assertEquals(List.of(), search.search(1, me.userId(), "лебедев", null, null).hits().stream()
                .filter(h -> h.name().contains("Скрытый")).toList());

        var limited = search.search(1, me.userId(), "мария", null, null).hits();
        assertEquals(1, limited.size());
        assertEquals(AccessLevel.LIMITED_PARENT, limited.get(0).level());

        var byYear = search.search(1, me.userId(), "", 1840, 1860);
        assertEquals(List.of("Григорий Орлов"), names(byYear.hits()));
        assertEquals(1850, byYear.hits().get(0).birthYear());

        var combined = search.search(1, me.userId(), "орлов", 1870, 1920);
        assertEquals(List.of("Пётр Орлов", "Фёдор Орлов"), names(combined.hits()));

        assertTrue(search.search(1, me.userId(), "100%", null, null).hits().isEmpty());
        assertTrue(search.search(1, me.userId(), "", null, null).hits().isEmpty());

        mvc.perform(get("/search").param("q", "федор").with(user(me))).andExpect(status().isOk())
                .andExpect(content().string(containsString("Фёдор Орлов")));
        mvc.perform(get("/api/search/persons").param("q", "орлов").param("from", "1900").with(user(me)))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Пётр Орлов")));
        mvc.perform(get("/search").param("from", "2000").param("to", "1900").with(user(me)))
                .andExpect(status().isOk()).andExpect(content().string(containsString("must not be after")));
    }
}
