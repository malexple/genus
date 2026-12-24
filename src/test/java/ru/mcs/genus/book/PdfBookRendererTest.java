package ru.mcs.genus.book;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.mcs.genus.archive.ArchiveExportService;
import ru.mcs.genus.archive.ArchiveExportService.ExportPlan;
import ru.mcs.genus.archive.ArchiveFormatException;
import ru.mcs.genus.archive.ArchiveModel.Manifest;
import ru.mcs.genus.archive.ArchiveModel.SchemaDoc;
import ru.mcs.genus.book.BookModel.AncestorRow;
import ru.mcs.genus.book.BookModel.BookData;
import ru.mcs.genus.book.BookModel.Card;
import ru.mcs.genus.book.BookModel.DescendantRow;
import ru.mcs.genus.book.BookModel.DocBlock;
import ru.mcs.genus.book.BookModel.Detail;
import ru.mcs.genus.book.BookModel.Relative;
import ru.mcs.genus.files.FileStore.StoredBlob;
import ru.mcs.genus.files.LocalFileStore;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

class PdfBookRendererTest {

    @TempDir
    Path dir;

    private static final byte[] ARCHIVE = "PK-fake-archive-bytes".getBytes(StandardCharsets.UTF_8);

    private byte[] png() throws IOException {
        BufferedImage img = new BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 400; x++) {
            for (int y = 0; y < 300; y++) {
                img.setRGB(x, y, (x * 3 + y * 7) & 0xFFFFFF);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    private PdfBookRenderer renderer(LocalFileStore store) throws IOException {
        ArchiveExportService export = mock(ArchiveExportService.class);
        doAnswer(inv -> {
            OutputStream o = inv.getArgument(1);
            o.write(ARCHIVE);
            return null;
        }).when(export).write(any(), any());
        return new PdfBookRenderer(store, export);
    }

    private BookData data(String photoKey, boolean withArchive) {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        String longText = "Строка биографии с длинным текстом. ".repeat(40) + "\nВторой абзац \uD83D\uDE00 с символом вне шрифта.";
        Card ca = new Card(a, "Иванов Пётр Сергеевич", "предок № 1", "1850-1910", "Мужской", "Кузнец из Калуги.",
                longText, List.of("Пётр Иванов (брачное)"), List.of("Рождение: 05.03.1850, Калуга", "Смерть: 1910"),
                List.of("Свадьба, 1875"), List.of(new Relative("Ребёнок", "Иванова Анна", b),
                new Relative("Родитель", "Закрытый Родственник", null)),
                List.of(new DocBlock("Автобиография", "Я родился в Калуге.\nМой отец был кузнецом.")),
                List.of("Метрическая книга, л. 5"), photoKey);
        Card cb = new Card(b, "Иванова Анна Петровна", "потомок 1.1", "1880-", "Женский", "", "", List.of(), List.of(),
                List.of(), List.of(new Relative("Отец", "Иванов Пётр Сергеевич", a)), List.of(), List.of(), null);
        ExportPlan plan = withArchive ? new ExportPlan("test.genus", new Manifest("genus-archive", 1, "x", "genus",
                Map.of(), 0, 0), new SchemaDoc(List.of(), List.of()), List.of(), List.of(), Map.of()) : null;
        return new BookData("Родословная: Иванов", "2 персоны", "24.12.2026", Detail.FULL,
                List.of(new AncestorRow(1, a, "Иванов Пётр Сергеевич", "1850-1910", "Калуга"),
                        new AncestorRow(2, b, "Иванова Анна Петровна", "1880-", "")),
                List.of(new DescendantRow("1", 0, a, "Иванов Пётр Сергеевич", "1850-1910"),
                        new DescendantRow("1.1", 1, b, "Иванова Анна Петровна", "1880-")),
                List.of(ca, cb), plan);
    }

    @Test
    void rendersCyrillicTextOutlinePhotoAndEmbeddedArchive() throws Exception {
        LocalFileStore store = new LocalFileStore(dir.resolve("files"));
        StoredBlob photo = store.put(new ByteArrayInputStream(png()), 10_000_000);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        renderer(store).render(data(photo.key(), true), out);

        byte[] pdf = out.toByteArray();
        assertEquals("%PDF-", new String(pdf, 0, 5, StandardCharsets.ISO_8859_1));
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            assertTrue(doc.getNumberOfPages() >= 6, "pages: " + doc.getNumberOfPages());
            String text = new PDFTextStripper().getText(doc);
            for (String expected : List.of("Родословная: Иванов", "Содержание", "Предки", "Потомки", "Персоны",
                    "Иванов Пётр Сергеевич", "Кузнец из Калуги", "Указатель имён", "Автобиография", "О книге")) {
                assertTrue(text.contains(expected), "missing: " + expected);
            }
            assertNotNull(doc.getDocumentCatalog().getDocumentOutline().getFirstChild());
            assertEquals("Предки", doc.getDocumentCatalog().getDocumentOutline().getFirstChild().getTitle());
            boolean hasImage = false;
            for (PDPage p : doc.getPages()) {
                PDResources res = p.getResources();
                for (COSName n : res.getXObjectNames()) {
                    hasImage |= res.isImageXObject(n);
                }
            }
            assertTrue(hasImage);
            assertEquals(1, doc.getPage(2).getAnnotations().size() > 0 ? 1 : 0);
        }

        Path file = dir.resolve("book.pdf");
        Files.write(file, pdf);
        PdfArchiveExtractor.unwrapIfPdf(file);
        assertArrayEquals(ARCHIVE, Files.readAllBytes(file));
    }

    @Test
    void pdfWithoutArchiveCannotBeUnwrappedAndOtherFilesAreUntouched() throws Exception {
        LocalFileStore store = new LocalFileStore(dir.resolve("files"));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        renderer(store).render(data(null, false), out);
        Path pdf = dir.resolve("plain.pdf");
        Files.write(pdf, out.toByteArray());
        assertThrows(ArchiveFormatException.class, () -> PdfArchiveExtractor.unwrapIfPdf(pdf));

        Path zip = dir.resolve("a.genus");
        Files.write(zip, new byte[]{'P', 'K', 3, 4, 0});
        PdfArchiveExtractor.unwrapIfPdf(zip);
        assertArrayEquals(new byte[]{'P', 'K', 3, 4, 0}, Files.readAllBytes(zip));
    }
}
