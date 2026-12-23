package ru.mcs.genus.schema;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ru.mcs.genus.security.AppUserRepository;
import ru.mcs.genus.security.GenusUserDetails;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class SetupWizardTest {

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
    SchemaService schema;

    private GenusUserDetails newUser(boolean admin) {
        UUID id = users.insert(1, UUID.randomUUID() + "@x.org", "U", "hash");
        admins.setAdmin(id, admin);
        return users.findById(1, id).orElseThrow();
    }

    @Test
    void adminWalksThroughObjectAndFieldWizards() throws Exception {
        GenusUserDetails admin = newUser(true);
        MockHttpSession s = new MockHttpSession();

        mvc.perform(post("/setup/objects/new").session(s).with(user(admin)).with(csrf())
                        .param("label", "Артефакт").param("pluralLabel", "Артефакты"))
                .andExpect(redirectedUrl("/setup/objects/new/review"));
        mvc.perform(get("/setup/objects/new/review").session(s).with(user(admin))).andExpect(status().isOk());
        mvc.perform(post("/setup/objects/new/create").session(s).with(user(admin)).with(csrf()))
                .andExpect(redirectedUrl("/setup/objects/Artefakt/fields/new"));

        mvc.perform(get("/setup/objects/Artefakt/fields/new").session(s).with(user(admin))).andExpect(status().isOk());
        mvc.perform(post("/setup/objects/Artefakt/fields/new").session(s).with(user(admin)).with(csrf())
                        .param("type", "TEXT"))
                .andExpect(redirectedUrl("/setup/objects/Artefakt/fields/new/details"));
        mvc.perform(get("/setup/objects/Artefakt/fields/new/details").session(s).with(user(admin)))
                .andExpect(status().isOk());
        mvc.perform(post("/setup/objects/Artefakt/fields/new/details").session(s).with(user(admin)).with(csrf())
                        .param("label", "Название").param("required", "true").param("indexed", "true")
                        .param("length", "200"))
                .andExpect(redirectedUrl("/setup/objects/Artefakt/fields/new/review"));
        mvc.perform(post("/setup/objects/Artefakt/fields/new/create").session(s).with(user(admin)).with(csrf()))
                .andExpect(redirectedUrl("/setup/objects/Artefakt"));
        mvc.perform(get("/setup/objects/Artefakt").session(s).with(user(admin))).andExpect(status().isOk());

        var detail = schema.getObject(1, admin.userId(), "Artefakt");
        assertEquals(1, detail.fields().size());
        assertEquals("Nazvanie", detail.fields().get(0).name());
        assertEquals(true, detail.fields().get(0).required());
        assertEquals(200, detail.fields().get(0).length());
    }

    @Test
    void nonAdminIsForbidden() throws Exception {
        GenusUserDetails plain = newUser(false);
        mvc.perform(get("/setup/objects").with(user(plain))).andExpect(status().isForbidden());
        mvc.perform(get("/api/schema/objects").with(user(plain))).andExpect(status().isForbidden());
    }
}
