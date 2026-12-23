package ru.mcs.genus.layout;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ru.mcs.genus.layout.LayoutDto.LayoutInfo;
import ru.mcs.genus.pivot.model.FieldType;
import ru.mcs.genus.pivot.model.MtRecord;
import ru.mcs.genus.pivot.service.RecordService;
import ru.mcs.genus.schema.AdminRepository;
import ru.mcs.genus.schema.SchemaDto.FieldRequest;
import ru.mcs.genus.schema.SchemaService;
import ru.mcs.genus.security.AppUserRepository;
import ru.mcs.genus.security.GenusUserDetails;
import ru.mcs.genus.security.TreeRepository;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class RecordFormIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired
    MockMvc mvc;
    @Autowired
    AppUserRepository users;
    @Autowired
    AdminRepository admins;
    @Autowired
    TreeRepository trees;
    @Autowired
    SchemaService schema;
    @Autowired
    LayoutService layouts;
    @Autowired
    RecordService records;

    private GenusUserDetails member(String role, boolean admin) {
        UUID id = users.insert(1, UUID.randomUUID() + "@x.org", "U", "hash");
        admins.setAdmin(id, admin);
        int tree = trees.insertTree(1, "T-" + UUID.randomUUID(), id);
        trees.addMember(tree, id, role);
        return users.findById(1, id).orElseThrow();
    }

    private static UUID guidFrom(MvcResult r) {
        String url = r.getResponse().getRedirectedUrl();
        return UUID.fromString(url.substring(url.lastIndexOf('/') + 1));
    }

    @Test
    void editorCreatesEditsAndDeletesPerson() throws Exception {
        GenusUserDetails editor = member("EDITOR", false);

        MvcResult created = mvc.perform(post("/records/new/Person").with(user(editor)).with(csrf())
                        .param("f.PrimaryName", "Иван Петров").param("f.Gender", "Male").param("f.IsLiving", "false"))
                .andExpect(redirectedUrlPattern("/records/*")).andReturn();
        UUID guid = guidFrom(created);
        assertEquals("Иван Петров", records.get(1, guid).getName());

        mvc.perform(get("/records/" + guid).with(user(editor))).andExpect(status().isOk())
                .andExpect(content().string(containsString("Иван Петров")))
                .andExpect(content().string(containsString("Изменить")));
        mvc.perform(get("/records/" + guid + "/edit").with(user(editor))).andExpect(status().isOk());

        mvc.perform(post("/records/" + guid + "/edit").with(user(editor)).with(csrf())
                        .param("f.PrimaryName", "Иван Петрович Петров").param("f.Gender", "Male")
                        .param("f.IsLiving", "false"))
                .andExpect(redirectedUrl("/records/" + guid));
        assertEquals("Иван Петрович Петров", records.get(1, guid).getName());

        mvc.perform(post("/records/" + guid + "/delete").with(user(editor)).with(csrf()))
                .andExpect(redirectedUrl("/persons"));
        mvc.perform(get("/records/" + guid).with(user(editor))).andExpect(status().isNotFound());
    }

    @Test
    void viewerCannotSaveAndSeesTheReason() throws Exception {
        GenusUserDetails viewer = member("VIEWER", false);
        mvc.perform(post("/records/new/Person").with(user(viewer)).with(csrf())
                        .param("f.PrimaryName", "Не создастся"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("EDITOR")));
    }

    @Test
    void invalidValueKeepsFormWithMessage() throws Exception {
        GenusUserDetails editor = member("EDITOR", false);
        mvc.perform(post("/records/new/Person").with(user(editor)).with(csrf())
                        .param("f.PrimaryName", "Ошибка").param("f.Gender", "Robot"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("picklist")))
                .andExpect(content().string(containsString("Ошибка")));
    }

    @Test
    void complexFieldTypesAreCollectedFromForm() throws Exception {
        GenusUserDetails both = member("EDITOR", true);
        schema.createObject(1, both.userId(), "Spot", "Место силы", null, null);
        schema.addField(1, both.userId(), "Spot", new FieldRequest("Title", "Название", FieldType.TEXT, true, true,
                false, null, null, null, null, null));
        schema.addField(1, both.userId(), "Spot", new FieldRequest("Tags", "Теги", FieldType.MULTIPICKLIST, false,
                true, false, null, null, null, List.of("a", "b", "c"), null));
        schema.addField(1, both.userId(), "Spot", new FieldRequest("Where", "Точка", FieldType.GEOPOINT, false, true,
                false, null, null, null, null, null));
        schema.addField(1, both.userId(), "Spot", new FieldRequest("Addr", "Адрес", FieldType.ADDRESS, false, false,
                false, null, null, null, null, null));
        schema.addField(1, both.userId(), "Spot", new FieldRequest("Seen", "Когда", FieldType.DATETIME, false, false,
                false, null, null, null, null, null));
        schema.addField(1, both.userId(), "Spot", new FieldRequest("Flag", "Флаг", FieldType.BOOLEAN, false, false,
                false, null, null, null, null, null));

        mvc.perform(get("/records/new/Spot").with(user(both))).andExpect(status().isOk())
                .andExpect(content().string(containsString("datetime-local")));

        MvcResult created = mvc.perform(post("/records/new/Spot").with(user(both)).with(csrf())
                        .param("f.Title", "Родник").param("f.Tags", "a", "c")
                        .param("f.Where", "54.5293, 36.2754")
                        .param("f.Addr.city", "Калуга").param("f.Addr.country", "RU")
                        .param("f.Seen", "2026-12-24T01:30").param("f.Flag", "true"))
                .andExpect(redirectedUrlPattern("/records/*")).andReturn();
        MtRecord rec = records.get(1, guidFrom(created));
        assertEquals("Родник", rec.getName());
        var fields = schema.getObject(1, both.userId(), "Spot").fields();
        java.util.function.Function<String, String> value = n -> rec.getValue(
                fields.stream().filter(f -> f.name().equals(n)).findFirst().orElseThrow().slot());
        assertEquals("a;c", value.apply("Tags"));
        assertEquals("54.5293,36.2754", value.apply("Where"));
        assertTrue(value.apply("Addr").contains("Калуга"));
        assertTrue(value.apply("Seen").startsWith("2026-12-24T01:30"));
        assertEquals("true", value.apply("Flag"));
    }

    @Test
    void adminEditsLayoutThroughWizard() throws Exception {
        GenusUserDetails admin = member("OWNER", true);
        MockHttpSession s = new MockHttpSession();
        String base = "/setup/objects/Event/layouts";

        mvc.perform(get(base + "/new").session(s).with(user(admin))).andExpect(redirectedUrl(base + "/wizard/1"));
        mvc.perform(post(base + "/wizard/1").session(s).with(user(admin)).with(csrf())
                        .param("name", "EventWizard").param("label", "Событие (мастер)"))
                .andExpect(redirectedUrl(base + "/wizard/2"));
        mvc.perform(get(base + "/wizard/2").session(s).with(user(admin))).andExpect(status().isOk());
        mvc.perform(post(base + "/wizard/2").session(s).with(user(admin)).with(csrf())
                        .param("sectionsText", "[Главное | 2]\nEventType\nTitle\n[Подробности | 1]\nDescription"))
                .andExpect(redirectedUrl(base + "/wizard/3"));
        mvc.perform(post(base + "/wizard/3").session(s).with(user(admin)).with(csrf())
                        .param("relatedText", "EventRole.Event | Участники | Person, Role"))
                .andExpect(redirectedUrl(base + "/wizard/review"));
        mvc.perform(get(base + "/wizard/review").session(s).with(user(admin))).andExpect(status().isOk())
                .andExpect(content().string(containsString("Подробности")));
        mvc.perform(post(base + "/wizard/save").session(s).with(user(admin)).with(csrf()))
                .andExpect(redirectedUrl(base));

        LayoutInfo saved = layouts.list(1, admin.userId(), "Event").stream()
                .filter(l -> l.name().equals("EventWizard")).findFirst().orElseThrow();
        assertEquals(2, saved.definition().sections().size());
        assertEquals("Участники", saved.definition().relatedLists().get(0).title());

        mvc.perform(post(base + "/assign").with(user(admin)).with(csrf()).param("layout", "EventWizard"))
                .andExpect(redirectedUrl(base));
        assertEquals("Главное", layouts.resolve(1, "Event", null, "VIEWER").sections().get(0).title());

        mvc.perform(get(base).with(user(admin))).andExpect(status().isOk());
        mvc.perform(get(base).with(user(member("EDITOR", false)))).andExpect(status().isForbidden());
    }
}
