package ru.mcs.genus.book;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ru.mcs.genus.archive.ArchiveImportService;
import ru.mcs.genus.archive.ArchiveImportService.Mode;
import ru.mcs.genus.archive.ArchiveImportService.Summary;
import ru.mcs.genus.archive.ExportSelection;
import ru.mcs.genus.book.BookModel.BookData;
import ru.mcs.genus.book.BookModel.BookOptions;
import ru.mcs.genus.book.BookModel.Detail;
import ru.mcs.genus.book.BookModel.Embed;
import ru.mcs.genus.files.AttachmentService;
import ru.mcs.genus.pivot.service.RecordService;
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
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
class BookIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    static final Path ROOT = tempDir();

    static Path tempDir() {
        try {
            return Files.createTempDirectory("genus-book-");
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
    RecordService records;
    @Autowired
    AppUserRepository users;
    @Autowired
    TreeRepository trees;
    @Autowired
    BookDataService books;
    @Autowired
    PdfBookRenderer renderer;
    @Autowired
    ArchiveImportService importer;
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

    private UUID rec(String object, String name, Map<String, String> values) {
        return records.create(1, object, null, name, values, null).getGuid();
    }

    private UUID person(String name, String gender, String bio) {
        Map<String, String> v = new java.util.HashMap<>(Map.of("PrimaryName", name, "Gender", gender));
        if (bio != null) {
            v.put("Biography", bio);
        }
        return rec("Person", name, v);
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

    private record Fixture(UUID uncle, GenusUserDetails me) {
    }

    private Fixture fixture() throws IOException {
        UUID g = person("Дед Григорий", "Male", null), f = person("Отец Фёдор", "Male", null);
        UUID u = person("Я Пётр", "Male", null);
        UUID uncle = person("Дядя Василий", "Male", "Дядя работал кузнецом в Калуге.");
        UUID c = person("Кузен Сергей", "Male", null);
        UUID cm = person("Мать Кузена", "Female", null), cmf = person("Скрытый Дед", "Male", null);
        parentChild(g, f);
        parentChild(f, u);
        parentChild(g, uncle);
        parentChild(uncle, c);
        parentChild(cm, c);
        parentChild(cmf, cm);
        rec("Fact", "b", Map.of("Person", uncle.toString(), "FactType", "Birth", "Date", "1850-03-05"));
        rec("Document", "Письмо", Map.of("Title", "Письмо брату", "Text", "Дорогой брат, пишу из Калуги.",
                "SubjectGuid", uncle.toString()));
        GenusUserDetails me = member("EDITOR", u);
        attachments.upload(1, me.userId(), uncle, null, "Портрет", null, "uncle.png", "image/png",
                new ByteArrayInputStream(png()));
        return new Fixture(uncle, me);
    }

    private BookOptions options(UUID root, Detail detail, boolean limited, boolean photos, Embed embed) {
        return new BookOptions(new ExportSelection(root, 0, 1, false, ExportSelection.Line.BOTH, false), null,
                detail, limited, photos, embed);
    }

    private byte[] render(BookData data) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        renderer.render(data, out);
        return out.toByteArray();
    }

    private static String text(byte[] pdf) throws IOException {
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(doc);
        }
    }

    @Test
    void bookContainsOnlyVisiblePeopleAndHonoursOptions() throws Exception {
        Fixture fx = fixture();
        byte[] full = render(books.prepare(1, fx.me().userId(), options(fx.uncle(), Detail.FULL, true, true, Embed.NONE)));
        String t = text(full);
        assertTrue(t.contains("Дядя Василий"));
        assertTrue(t.contains("Кузен Сергей"));
        assertTrue(t.contains("кузнецом"));
        assertTrue(t.contains("Дорогой брат"));
        assertTrue(t.contains("05.03.1850"));
        assertTrue(t.contains("Мать Кузена"));
        assertFalse(t.contains("Скрытый"));
        try (PDDocument doc = Loader.loadPDF(full)) {
            boolean hasImage = false;
            for (PDPage p : doc.getPages()) {
                PDResources res = p.getResources();
                for (COSName n : res.getXObjectNames()) {
                    hasImage |= res.isImageXObject(n);
                }
            }
            assertTrue(hasImage);
        }

        String noLimited = text(render(books.prepare(1, fx.me().userId(),
                options(fx.uncle(), Detail.FULL, false, false, Embed.NONE))));
        assertFalse(noLimited.contains("Мать Кузена"));

        String brief = text(render(books.prepare(1, fx.me().userId(),
                options(fx.uncle(), Detail.BRIEF, false, false, Embed.NONE))));
        assertTrue(brief.contains("Дядя Василий"));
        assertFalse(brief.contains("кузнецом"));
        assertFalse(brief.contains("Дорогой брат"));
    }

    @Test
    void embeddedArchiveCanBeImportedBack() throws Exception {
        Fixture fx = fixture();
        byte[] pdf = render(books.prepare(1, fx.me().userId(),
                options(fx.uncle(), Detail.FULL, false, true, Embed.FULL)));
        Path file = Files.createTempFile(ROOT, "book-", ".pdf");
        Files.write(file, pdf);
        PdfArchiveExtractor.unwrapIfPdf(file);

        GenusUserDetails other = member("EDITOR", null);
        Summary s = importer.preview(1, other.userId(), file, Mode.COPY);
        assertTrue(s.ok(), () -> String.valueOf(s.errors()));
        assertEquals(2, s.byObject().get("Person"));
        assertEquals(1, s.attachments());
    }

    @Test
    void webFormBuildAndPdfImportPreview() throws Exception {
        Fixture fx = fixture();
        mvc.perform(get("/book/" + fx.uncle()).with(user(fx.me()))).andExpect(status().isOk())
                .andExpect(content().string(containsString("PDF")));

        MvcResult started = mvc.perform(post("/book/" + fx.uncle()).with(user(fx.me())).with(csrf())
                        .param("ancestors", "0").param("descendants", "1").param("embed", "DATA"))
                .andExpect(request().asyncStarted()).andReturn();
        byte[] body = mvc.perform(asyncDispatch(started)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertEquals("%PDF-", new String(body, 0, 5, java.nio.charset.StandardCharsets.ISO_8859_1));

        GenusUserDetails other = member("EDITOR", null);
        mvc.perform(multipart("/import/preview")
                        .file(new MockMultipartFile("file", "book.pdf", "application/pdf", body))
                        .with(user(other)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Person")));
    }
}
