package ru.mcs.genus.files;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ru.mcs.genus.files.AttachmentService.AttachmentInfo;
import ru.mcs.genus.pivot.service.RecordService;
import ru.mcs.genus.security.AppUserRepository;
import ru.mcs.genus.security.GenusUserDetails;
import ru.mcs.genus.security.TreeRepository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class AttachmentIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    static final Path ROOT = tempDir();

    static Path tempDir() {
        try {
            return Files.createTempDirectory("genus-files-");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("genus.files.root", ROOT::toString);
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    AppUserRepository users;
    @Autowired
    TreeRepository trees;
    @Autowired
    RecordService records;
    @Autowired
    AttachmentService attachments;

    private GenusUserDetails member(String role, UUID person) {
        UUID id = users.insert(1, UUID.randomUUID() + "@x.org", "U", "hash");
        if (person != null) {
            users.setPersonGuid(1, id, person);
        }
        int tree = trees.insertTree(1, "T-" + UUID.randomUUID(), id);
        trees.addMember(tree, id, role);
        return users.findById(1, id).orElseThrow();
    }

    private UUID person(String name) {
        return records.create(1, "Person", null, name, Map.of("PrimaryName", name), null).getGuid();
    }

    private long storedFiles() throws IOException {
        try (Stream<Path> s = Files.walk(ROOT)) {
            return s.filter(Files::isRegularFile).count();
        }
    }

    @Test
    void uploadDownloadThumbnailAndDelete() throws Exception {
        UUID p = person("Дед");
        GenusUserDetails editor = member("EDITOR", p);
        byte[] png = ThumbnailServiceTest.png(800, 400);
        long baseline = storedFiles();

        mvc.perform(multipart("/records/{g}/files", p)
                        .file(new MockMultipartFile("file", "дед.png", "image/png", png))
                        .param("title", "Портрет").with(user(editor)).with(csrf()))
                .andExpect(redirectedUrl("/records/" + p + "/files"));

        AttachmentInfo info = attachments.page(1, editor.userId(), p).items().get(0);
        assertEquals("PHOTO", info.kind());
        assertTrue(info.hasThumb());
        assertEquals("Портрет", info.title());

        byte[] body = mvc.perform(get("/files/" + info.id()).with(user(editor)))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andReturn().getResponse().getContentAsByteArray();
        assertArrayEquals(png, body);
        mvc.perform(get("/files/" + info.id()).param("thumb", "true").with(user(editor)))
                .andExpect(status().isOk()).andExpect(content().contentType("image/jpeg"));
        mvc.perform(get("/records/" + p + "/files").with(user(editor))).andExpect(status().isOk());

        mvc.perform(post("/files/" + info.id() + "/primary").with(user(editor)).with(csrf()))
                .andExpect(redirectedUrl("/records/" + p + "/files"));
        assertTrue(attachments.page(1, editor.userId(), p).items().get(0).primary());

        mvc.perform(post("/files/" + info.id() + "/delete").with(user(editor)).with(csrf()))
                .andExpect(redirectedUrl("/records/" + p + "/files"));
        mvc.perform(get("/files/" + info.id()).with(user(editor))).andExpect(status().isNotFound());
        assertEquals(baseline, storedFiles());
    }

    @Test
    void invisibleRecordsHideTheirFilesAndViewersCannotUpload() throws Exception {
        UUID p = person("Закрытый");
        GenusUserDetails owner = member("EDITOR", p);
        AttachmentInfo info = attachments.upload(1, owner.userId(), p, null, null, null, "a.pdf",
                "application/pdf", new java.io.ByteArrayInputStream("%PDF-1.4".getBytes()));

        GenusUserDetails stranger = member("EDITOR", person("Чужой"));
        mvc.perform(get("/files/" + info.id()).with(user(stranger))).andExpect(status().isNotFound());
        mvc.perform(get("/records/" + p + "/files").with(user(stranger))).andExpect(status().isNotFound());

        GenusUserDetails viewer = member("VIEWER", p);
        mvc.perform(get("/files/" + info.id()).with(user(viewer))).andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("inline")));
        mvc.perform(multipart("/records/{g}/files", p)
                        .file(new MockMultipartFile("file", "x.txt", "text/plain", "x".getBytes()))
                        .with(user(viewer)).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    void dangerousTypesAreAlwaysDownloadedAndNamesAreCleaned() throws Exception {
        UUID p = person("Автор");
        GenusUserDetails editor = member("EDITOR", p);
        AttachmentInfo svg = attachments.upload(1, editor.userId(), p, "OTHER", null, null, "..\\..\\evil.svg",
                "image/svg+xml", new java.io.ByteArrayInputStream("<svg onload=alert(1)/>".getBytes()));
        assertEquals("evil.svg", svg.fileName());
        mvc.perform(get("/files/" + svg.id()).with(user(editor))).andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("attachment")));
    }
}
