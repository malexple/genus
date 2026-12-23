package ru.mcs.genus.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ru.mcs.genus.access.AccessException;
import ru.mcs.genus.pivot.service.RecordService;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class AuthIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired
    MockMvc mvc;
    @Autowired
    AppUserRepository users;
    @Autowired
    TreeRepository trees;
    @Autowired
    InvitationService invitations;
    @Autowired
    RecordService records;
    @Autowired
    PasswordEncoder encoder;

    private UUID newUser(String email, String password) {
        return users.insert(1, email, "Test", encoder.encode(password));
    }

    private UUID person(String name) {
        return records.create(1, "Person", null, name, Map.of("PrimaryName", name), null).getGuid();
    }

    @Test
    void anonymousIsRedirectedToLogin() throws Exception {
        mvc.perform(get("/")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/api/persons")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/login")).andExpect(status().isOk());
    }

    @Test
    void passwordLoginWorksAndWrongPasswordFails() throws Exception {
        String email = UUID.randomUUID() + "@x.org";
        newUser(email, "correct horse battery");
        mvc.perform(post("/login").with(csrf()).param("username", email).param("password", "correct horse battery"))
                .andExpect(redirectedUrl("/"));
        mvc.perform(post("/login").with(csrf()).param("username", email).param("password", "wrong"))
                .andExpect(redirectedUrl("/login?error"));
    }

    @Test
    void totpIsRequiredWhenEnabled() throws Exception {
        String email = UUID.randomUUID() + "@x.org";
        UUID id = newUser(email, "correct horse battery");
        String secret = Totp.newSecret();
        users.setTotpSecret(id, secret);
        users.setTotpEnabled(id, true);

        mvc.perform(post("/login").with(csrf()).param("username", email).param("password", "correct horse battery"))
                .andExpect(redirectedUrl("/login?error"));
        mvc.perform(post("/login").with(csrf()).param("username", email).param("password", "correct horse battery")
                        .param("totp", Totp.currentCode(secret, Instant.now())))
                .andExpect(redirectedUrl("/"));
    }

    @Test
    void invitationRegistersUserLinksPersonAndIsSingleUse() {
        UUID owner = newUser(UUID.randomUUID() + "@x.org", "correct horse battery");
        int treeId = trees.insertTree(1, "T-" + UUID.randomUUID(), owner);
        trees.addMember(treeId, owner, "OWNER");
        UUID ownerPerson = person("Owner");
        users.setPersonGuid(1, owner, ownerPerson);

        var inv = invitations.create(1, treeId, owner, "VIEWER", ownerPerson, 1, Duration.ofDays(1));
        String email = UUID.randomUUID() + "@x.org";
        UUID newUser = invitations.register(1, inv.token(), email, "Guest", "another long password");

        assertEquals(ownerPerson, users.findById(1, newUser).orElseThrow().personGuid());
        assertEquals("VIEWER", trees.memberRole(treeId, newUser).orElseThrow());
        assertNotEquals("another long password", users.findById(1, newUser).orElseThrow().passwordHash());

        assertThrows(AccessException.class, () ->
                invitations.register(1, inv.token(), UUID.randomUUID() + "@x.org", "Second", "another long password"));
    }

    @Test
    void invitationCannotLinkPersonOutsideOwnersVisibility() {
        UUID owner = newUser(UUID.randomUUID() + "@x.org", "correct horse battery");
        int treeId = trees.insertTree(1, "T-" + UUID.randomUUID(), owner);
        trees.addMember(treeId, owner, "OWNER");
        users.setPersonGuid(1, owner, person("Owner"));
        UUID stranger = person("Stranger");

        assertThrows(AccessException.class,
                () -> invitations.create(1, treeId, owner, "VIEWER", stranger, 1, Duration.ofDays(1)));
    }

    @Test
    void onlyOwnerCanInvite() {
        UUID owner = newUser(UUID.randomUUID() + "@x.org", "correct horse battery");
        UUID viewer = newUser(UUID.randomUUID() + "@x.org", "correct horse battery");
        int treeId = trees.insertTree(1, "T-" + UUID.randomUUID(), owner);
        trees.addMember(treeId, owner, "OWNER");
        trees.addMember(treeId, viewer, "VIEWER");

        assertThrows(AccessException.class,
                () -> invitations.create(1, treeId, viewer, "VIEWER", null, 1, Duration.ofDays(1)));
    }
}
