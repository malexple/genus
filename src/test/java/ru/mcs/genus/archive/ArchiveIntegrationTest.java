package ru.mcs.genus.archive;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ru.mcs.genus.access.AccessException;
import ru.mcs.genus.access.AccessLevel;
import ru.mcs.genus.access.RecordLinkRepository;
import ru.mcs.genus.access.VisibilityService;
import ru.mcs.genus.archive.ArchiveExportService.ExportPlan;
import ru.mcs.genus.archive.ArchiveImportService.Mode;
import ru.mcs.genus.archive.ArchiveImportService.Summary;
import ru.mcs.genus.archive.ArchiveModel.RecordLine;
import ru.mcs.genus.files.AttachmentService;
import ru.mcs.genus.pivot.service.RecordService;
import ru.mcs.genus.schema.AdminRepository;
import ru.mcs.genus.security.AppUserRepository;
import ru.mcs.genus.security.GenusUserDetails;
import ru.mcs.genus.security.TreeRepository;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class ArchiveIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    static final Path ROOT = tempDir();

    static Path tempDir() {
        try {
            return Files.createTempDirectory("genus-archive-");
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
    JdbcClient jdbc;
    @Autowired
    RecordService records;
    @Autowired
    AppUserRepository users;
    @Autowired
    AdminRepository admins;
    @Autowired
    TreeRepository trees;
    @Autowired
    ArchiveExportService export;
    @Autowired
    ArchiveImportService importer;
    @Autowired
    AttachmentService attachments;
    @Autowired
    VisibilityService visibility;
    @Autowired
    RecordLinkRepository links;

    private GenusUserDetails member(String role, UUID person, boolean admin) {
        UUID id = users.insert(1, UUID.randomUUID() + "@x.org", "U", "hash");
        if (person != null) {
            users.setPersonGuid(1, id, person);
        }
        admins.setAdmin(id, admin);
        int tree = trees.insertTree(1, "T-" + UUID.randomUUID(), id);
        trees.addMember(tree, id, role);
        return users.findById(1, id).orElseThrow();
    }

    private UUID rec(String object, String name, Map<String, String> values) {
        return records.create(1, object, null, name, values, null).getGuid();
    }

    private UUID person(String name, String gender) {
        return rec("Person", name, Map.of("PrimaryName", name, "Gender", gender));
    }

    private void parentChild(UUID parent, UUID child) {
        rec("Relationship", "pc", Map.of("Person1", parent.toString(), "Person2", child.toString(),
                "RelType", "ParentChild", "Kinship", "Biological", "IsBlood", "true"));
    }

    private static byte[] png() throws IOException {
        BufferedImage img = new BufferedImage(300, 200, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 300; x++) {
            for (int y = 0; y < 200; y++) {
                img.setRGB(x, y, (x * 5 + y * 11) & 0xFFFFFF);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    private static Set<String> personNames(ExportPlan plan) {
        return plan.records().stream().filter(r -> r.object().equals("Person")).map(RecordLine::name)
                .collect(Collectors.toSet());
    }

    private static byte[] rewrite(byte[] zip, String entry, UnaryOperator<String> change) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip));
             ZipOutputStream out = new ZipOutputStream(bos)) {
            ZipEntry e;
            while ((e = in.getNextEntry()) != null) {
                byte[] data = in.readAllBytes();
                if (e.getName().equals(entry)) {
                    data = change.apply(new String(data, java.nio.charset.StandardCharsets.UTF_8))
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8);
                }
                out.putNextEntry(new ZipEntry(e.getName()));
                out.write(data);
                out.closeEntry();
            }
        }
        return bos.toByteArray();
    }

    private Path file(byte[] bytes) throws IOException {
        Path p = Files.createTempFile(ROOT, "test-", ".genus");
        Files.write(p, bytes);
        return p;
    }

    private byte[] bytes(ExportPlan plan) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        export.write(plan, bos);
        return bos.toByteArray();
    }

    /** Граф: дед -> отец -> я -> сын, дядя; чужая ветка с закрытым человеком. */
    private record Fixture(UUID g, UUID f, UUID u, UUID ch, UUID cmf, UUID place, GenusUserDetails me, byte[] png) {
    }

    private Fixture fixture() throws IOException {
        UUID g = person("Дед", "Male"), f = person("Отец", "Male"), u = person("Я", "Male");
        UUID uncle = person("Дядя", "Male"), ch = person("Сын", "Male");
        UUID cm = person("Мать кузена", "Female"), cmf = person("Скрытый", "Male");
        parentChild(g, f);
        parentChild(f, u);
        parentChild(g, uncle);
        parentChild(u, ch);
        parentChild(cmf, cm);
        GenusUserDetails me = member("EDITOR", u, false);

        UUID place = rec("PlaceDescription", "Калуга", Map.of("Name", "Калуга"));
        UUID factU = rec("Fact", "f", Map.of("Person", u.toString(), "FactType", "Residence", "Place", place.toString()));
        rec("Fact", "hidden", Map.of("Person", cmf.toString(), "FactType", "Residence"));
        rec("Name", "n", Map.of("Person", u.toString(), "FullText", "Я Я Я"));
        UUID src = rec("SourceDescription", "Метрика", Map.of("Title", "Метрика"));
        rec("SourceReference", "r", Map.of("Source", src.toString(), "SubjectGuid", factU.toString()));
        rec("Document", "Автобиография", Map.of("Title", "Автобиография", "SubjectGuid", u.toString()));
        UUID ev = rec("Event", "e1", Map.of("EventType", "Birth", "Place", place.toString()));
        rec("EventRole", "er", Map.of("Event", ev.toString(), "Person", u.toString(), "Role", "Principal"));
        UUID ev2 = rec("Event", "e2", Map.of("EventType", "Birth"));
        rec("EventRole", "er2", Map.of("Event", ev2.toString(), "Person", cmf.toString(), "Role", "Principal"));
        byte[] png = png();
        attachments.upload(1, me.userId(), u, null, "Портрет", null, "ja.png", "image/png", new ByteArrayInputStream(png));
        return new Fixture(g, f, u, ch, cmf, place, me, png);
    }

    @Test
    void exportContainsOnlyAllowedRecordsAndImportsAsCopy() throws Exception {
        Fixture fx = fixture();
        ExportPlan plan = export.prepare(1, fx.me().userId(),
                new ExportSelection(fx.u(), 2, 1, false, ExportSelection.Line.BOTH, true));

        Map<String, Integer> c = plan.manifest().counts();
        assertEquals(4, c.get("Person"));
        assertEquals(3, c.get("Relationship"));
        assertEquals(1, c.get("Fact"));
        assertEquals(1, c.get("Name"));
        assertEquals(1, c.get("SourceDescription"));
        assertEquals(1, c.get("SourceReference"));
        assertEquals(1, c.get("Document"));
        assertEquals(1, c.get("Event"));
        assertEquals(1, c.get("EventRole"));
        assertEquals(1, c.get("PlaceDescription"));
        assertEquals(1, plan.manifest().attachments());
        assertEquals(0, plan.manifest().droppedLinks());
        assertEquals(Set.of("Дед", "Отец", "Я", "Сын"), personNames(plan));

        byte[] zip = bytes(plan);
        Set<String> entries = new HashSet<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e;
            while ((e = in.getNextEntry()) != null) {
                entries.add(e.getName());
            }
        }
        assertTrue(entries.containsAll(Set.of("manifest.json", "schema.json", "data/records.ndjson",
                "data/attachments.ndjson")));
        assertEquals(5, entries.size());

        GenusUserDetails other = member("EDITOR", null, false);
        Path file = file(zip);
        Summary pre = importer.preview(1, other.userId(), file, Mode.COPY);
        assertTrue(pre.ok(), () -> String.valueOf(pre.errors()));
        assertEquals(4, pre.byObject().get("Person"));
        assertEquals(0, visibility.visibility(1, other.userId()).size());

        importer.run(1, other.userId(), file, Mode.COPY);

        Map<UUID, AccessLevel> seen = visibility.visibility(1, other.userId());
        assertEquals(4, seen.size());
        assertTrue(seen.values().stream().allMatch(l -> l == AccessLevel.FULL));
        assertTrue(seen.keySet().stream().noneMatch(Set.of(fx.g(), fx.f(), fx.u(), fx.ch())::contains));
        Integer edges = jdbc.sql("SELECT count(*) FROM rel_edge WHERE person1_guid IN (:p) AND person2_guid IN (:p)")
                .param("p", List.copyOf(seen.keySet())).query(Integer.class).single();
        assertEquals(3, edges);

        UUID newU = jdbc.sql("SELECT guid FROM mt_data WHERE created_by = :u AND name = 'Я'")
                .param("u", other.userId()).query(UUID.class).single();
        var files = attachments.page(1, other.userId(), newU).items();
        assertEquals(1, files.size());
        assertEquals("Портрет", files.get(0).title());
        try (var in = attachments.open(1, other.userId(), files.get(0).id(), false).stream()) {
            assertTrue(java.util.Arrays.equals(fx.png(), in.readAllBytes()));
        }

        UUID newPlace = jdbc.sql("SELECT guid FROM mt_data WHERE created_by = :u AND name = 'Калуга'")
                .param("u", other.userId()).query(UUID.class).single();
        assertFalse(newPlace.equals(fx.place()));
        assertEquals(1, links.findReferencing(1, "Fact", "Place", newPlace).size());
        assertEquals(1, links.findReferencing(1, "Event", "Place", newPlace).size());
        assertEquals(1, links.findReferencing(1, "Fact", "Place", fx.place()).size());
    }

    @Test
    void lineAndSiblingSelection() throws Exception {
        UUID ff = person("ОО", "Male"), mf = person("МО", "Male"), f = person("Отец", "Male");
        UUID m = person("Мать", "Female"), u = person("Я", "Male"), s = person("Брат по отцу", "Male");
        UUID s2 = person("Брат по матери", "Male");
        parentChild(ff, f);
        parentChild(mf, m);
        parentChild(f, u);
        parentChild(m, u);
        parentChild(f, s);
        parentChild(m, s2);
        GenusUserDetails me = member("EDITOR", u, false);

        var paternal = export.prepare(1, me.userId(), new ExportSelection(u, 2, 0, false, ExportSelection.Line.PATERNAL, false));
        assertEquals(Set.of("Я", "Отец", "ОО"), personNames(paternal));
        var maternal = export.prepare(1, me.userId(), new ExportSelection(u, 2, 0, false, ExportSelection.Line.MATERNAL, false));
        assertEquals(Set.of("Я", "Мать", "МО"), personNames(maternal));
        var both = export.prepare(1, me.userId(), new ExportSelection(u, 2, 0, false, ExportSelection.Line.BOTH, false));
        assertEquals(5, personNames(both).size());
        var withSiblings = export.prepare(1, me.userId(), new ExportSelection(u, 1, 0, true, ExportSelection.Line.PATERNAL, false));
        assertEquals(Set.of("Я", "Отец", "Брат по отцу"), personNames(withSiblings));
    }

    @Test
    void hiddenRootAndWrongRolesAreRejected() throws Exception {
        Fixture fx = fixture();
        assertThrows(AccessException.class, () -> export.prepare(1, fx.me().userId(),
                new ExportSelection(fx.cmf(), 1, 1, false, ExportSelection.Line.BOTH, false)));

        ExportPlan plan = export.prepare(1, fx.me().userId(),
                new ExportSelection(fx.u(), 1, 0, false, ExportSelection.Line.BOTH, false));
        Path file = file(bytes(plan));
        GenusUserDetails viewer = member("VIEWER", null, false);
        assertThrows(AccessException.class, () -> importer.preview(1, viewer.userId(), file, Mode.COPY));
        GenusUserDetails editor = member("EDITOR", null, false);
        assertThrows(AccessException.class, () -> importer.preview(1, editor.userId(), file, Mode.RESTORE));
    }

    @Test
    void brokenArchivesProduceErrorsAndWriteNothing() throws Exception {
        Fixture fx = fixture();
        byte[] zip = bytes(export.prepare(1, fx.me().userId(),
                new ExportSelection(fx.u(), 1, 0, false, ExportSelection.Line.BOTH, false)));
        GenusUserDetails other = member("EDITOR", null, false);

        Path unknownObject = file(rewrite(zip, "data/records.ndjson", s -> s.replace("\"object\":\"Fact\"", "\"object\":\"Nope\"")));
        Summary s1 = importer.preview(1, other.userId(), unknownObject, Mode.COPY);
        assertFalse(s1.ok());
        assertTrue(s1.errors().stream().anyMatch(e -> e.contains("Nope")));
        assertThrows(ImportException.class, () -> importer.run(1, other.userId(), unknownObject, Mode.COPY));

        Path wrongFormat = file(rewrite(zip, "manifest.json", s -> s.replace("genus-archive", "other-archive")));
        assertFalse(importer.preview(1, other.userId(), wrongFormat, Mode.COPY).ok());

        Path badValue = file(rewrite(zip, "data/records.ndjson", s -> s.replace("\"Gender\":\"Male\"", "\"Gender\":\"Robot\"")));
        Summary s3 = importer.preview(1, other.userId(), badValue, Mode.COPY);
        assertFalse(s3.ok());
        assertTrue(s3.errors().stream().anyMatch(e -> e.contains("Robot")));

        assertThrows(ImportException.class, () -> importer.run(1, other.userId(), badValue, Mode.COPY));
        assertEquals(0, visibility.visibility(1, other.userId()).size());
    }

    @Test
    void restoreByAdminReportsExistingGuids() throws Exception {
        Fixture fx = fixture();
        byte[] zip = bytes(export.prepare(1, fx.me().userId(),
                new ExportSelection(fx.u(), 1, 0, false, ExportSelection.Line.BOTH, false)));
        GenusUserDetails admin = member("EDITOR", null, true);
        Summary s = importer.preview(1, admin.userId(), file(zip), Mode.RESTORE);
        assertFalse(s.ok());
        assertTrue(s.errors().stream().anyMatch(e -> e.contains("already exists")));
    }

    @Test
    void webExportAndImportPreview() throws Exception {
        Fixture fx = fixture();
        mvc.perform(get("/export/" + fx.u()).with(user(fx.me()))).andExpect(status().isOk())
                .andExpect(content().string(containsString(".genus")));
        mvc.perform(get("/export/" + fx.cmf()).with(user(fx.me()))).andExpect(status().isNotFound());

        MvcResult started = mvc.perform(post("/export/" + fx.u()).with(user(fx.me())).with(csrf())
                        .param("ancestors", "2").param("descendants", "1").param("files", "true"))
                .andExpect(request().asyncStarted()).andReturn();
        byte[] body = mvc.perform(asyncDispatch(started)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertEquals('P', body[0]);
        assertEquals('K', body[1]);

        GenusUserDetails other = member("EDITOR", null, false);
        mvc.perform(multipart("/import/preview")
                        .file(new MockMultipartFile("file", "a.genus", "application/octet-stream", body))
                        .with(user(other)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Person")));
        mvc.perform(multipart("/import/preview")
                        .file(new MockMultipartFile("file", "a.genus", "application/octet-stream", "not a zip".getBytes()))
                        .with(user(other)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("not a valid")));
    }
}
