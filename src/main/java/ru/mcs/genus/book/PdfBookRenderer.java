package ru.mcs.genus.book;

import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDDocumentNameDictionary;
import org.apache.pdfbox.pdmodel.PDEmbeddedFilesNameTreeNode;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification;
import org.apache.pdfbox.pdmodel.common.filespecification.PDEmbeddedFile;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionGoTo;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageXYZDestination;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.springframework.stereotype.Component;
import ru.mcs.genus.archive.ArchiveExportService;
import ru.mcs.genus.book.BookModel.AncestorRow;
import ru.mcs.genus.book.BookModel.BookData;
import ru.mcs.genus.book.BookModel.Card;
import ru.mcs.genus.book.BookModel.DescendantRow;
import ru.mcs.genus.book.BookModel.DocBlock;
import ru.mcs.genus.book.BookModel.Relative;
import ru.mcs.genus.files.FileStore;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * PDF-книга на PDFBox со шрифтом DejaVu Sans (кириллица). Оглавление и номера страниц заполняются после вёрстки,
 * ссылки на страницы персон и закладки добавляются в конце. Архив .genus вкладывается как файл PDF.
 */
@Component
public class PdfBookRenderer {

    static final PDRectangle PAGE = PDRectangle.A4;
    static final float MARGIN = 56f;
    static final float BOTTOM = 64f;

    private final FileStore store;
    private final ArchiveExportService export;

    public PdfBookRenderer(FileStore store, ArchiveExportService export) {
        this.store = store;
        this.export = export;
    }

    public void render(BookData data, OutputStream out) throws IOException {
        Path archive = null;
        try (PDDocument doc = new PDDocument(IOUtils.createTempFileOnlyStreamCache())) {
            new Run(doc, data).build();
            if (data.archivePlan() != null) {
                archive = Files.createTempFile("genus-book-", ".genus");
                try (OutputStream o = Files.newOutputStream(archive)) {
                    export.write(data.archivePlan(), o);
                }
                embed(doc, archive, data.archivePlan().fileName());
            }
            doc.save(out);
        } finally {
            if (archive != null) {
                Files.deleteIfExists(archive);
            }
        }
    }

    private static void embed(PDDocument doc, Path file, String name) throws IOException {
        PDEmbeddedFile ef;
        try (InputStream in = Files.newInputStream(file)) {
            ef = new PDEmbeddedFile(doc, in);
        }
        ef.setSubtype("application/zip");
        ef.setSize((int) Math.min(Files.size(file), Integer.MAX_VALUE));
        ef.setCreationDate(Calendar.getInstance());
        PDComplexFileSpecification spec = new PDComplexFileSpecification();
        spec.setFile(name);
        spec.setFileUnicode(name);
        spec.setEmbeddedFile(ef);
        spec.setEmbeddedFileUnicode(ef);
        spec.setFileDescription("Архив Genus (.genus) для обратной загрузки родословной");
        PDEmbeddedFilesNameTreeNode tree = new PDEmbeddedFilesNameTreeNode();
        tree.setNames(Map.of(name, spec));
        PDDocumentNameDictionary names = new PDDocumentNameDictionary(doc.getDocumentCatalog());
        names.setEmbeddedFiles(tree);
        doc.getDocumentCatalog().setNames(names);
    }

    private record PendingLink(PDPage page, float x, float y, float w, float h, UUID target, PDPage explicitTarget) {
    }

    private record TocEntry(String title, PDPage page) {
    }

    private final class Run {

        private final PDDocument doc;
        private final BookData d;
        private PDFont reg;
        private PDFont bold;
        private PDPage page;
        private PDPageContentStream cs;
        private float y;
        private PDPage tocPage;
        private PDDocumentOutline outline;
        private PDOutlineItem peopleItem;
        private final Map<UUID, PDPage> personPage = new HashMap<>();
        private final List<PendingLink> links = new ArrayList<>();
        private final List<TocEntry> toc = new ArrayList<>();
        private final Map<PDFont, Map<Integer, Boolean>> glyphs = new IdentityHashMap<>();
        private final Map<String, PDPage> indexPages = new HashMap<>();

        Run(PDDocument doc, BookData d) {
            this.doc = doc;
            this.d = d;
        }

        void build() throws IOException {
            try (InputStream r = PdfBookRenderer.class.getResourceAsStream("/fonts/DejaVuSans.ttf");
                 InputStream b = PdfBookRenderer.class.getResourceAsStream("/fonts/DejaVuSans-Bold.ttf")) {
                if (r == null || b == null) {
                    throw new IOException("Fonts are missing in the application resources");
                }
                reg = PDType0Font.load(doc, r);
                bold = PDType0Font.load(doc, b);
            }
            outline = new PDDocumentOutline();
            doc.getDocumentCatalog().setDocumentOutline(outline);

            titlePage();
            tocPage = addPage();
            if (d.ancestors().size() > 1) {
                ancestorsSection();
            }
            if (d.descendants().size() > 1) {
                descendantsSection();
            }
            peopleSection();
            indexSection();
            aboutSection();
            closeCs();

            fillToc();
            addFooters();
            addLinks();
            PDDocumentInformation info = new PDDocumentInformation();
            info.setTitle(safe(reg, d.title()));
            info.setCreator("Genus");
            doc.setDocumentInformation(info);
        }

        private PDPage addPage() {
            PDPage p = new PDPage(PAGE);
            doc.addPage(p);
            return p;
        }

        private void startPage() throws IOException {
            closeCs();
            page = addPage();
            cs = new PDPageContentStream(doc, page);
            y = PAGE.getHeight() - MARGIN;
        }

        private void closeCs() throws IOException {
            if (cs != null) {
                cs.close();
                cs = null;
            }
        }

        private void ensure(float h) throws IOException {
            if (y - h < BOTTOM) {
                startPage();
            }
        }

        private float width() {
            return PAGE.getWidth() - 2 * MARGIN;
        }

        private void titlePage() throws IOException {
            startPage();
            y = PAGE.getHeight() - 230;
            for (String line : wrap(bold, d.title(), 26, width())) {
                float w = textWidth(bold, line, 26);
                y -= 34;
                draw(line, bold, 26, (PAGE.getWidth() - w) / 2);
            }
            y -= 20;
            for (String s : List.of(d.subtitle(), "Составлено " + d.generatedOn())) {
                float w = textWidth(reg, s, 13);
                y -= 22;
                draw(s, reg, 13, (PAGE.getWidth() - w) / 2);
            }
            String foot = "Genus";
            draw(foot, reg, 10, (PAGE.getWidth() - textWidth(reg, foot, 10)) / 2, 70);
        }

        private PDOutlineItem section(String title) throws IOException {
            startPage();
            toc.add(new TocEntry(title, page));
            PDOutlineItem item = new PDOutlineItem();
            item.setTitle(safe(reg, title));
            item.setDestination(page);
            outline.addLast(item);
            y -= 4;
            y -= 22;
            draw(title, bold, 18, MARGIN);
            y -= 8;
            return item;
        }

        private void ancestorsSection() throws IOException {
            section("Предки");
            long lastGen = -1;
            for (AncestorRow a : d.ancestors()) {
                long gen = 63 - Long.numberOfLeadingZeros(a.number());
                if (gen != lastGen) {
                    lastGen = gen;
                    ensure(40);
                    y -= 10;
                    y -= 16;
                    draw(generationTitle(gen), bold, 11, MARGIN);
                }
                String text = a.number() + ".  " + a.name() + (a.years().isEmpty() ? "" : " (" + a.years() + ")")
                        + (a.birthPlace().isEmpty() ? "" : ", " + a.birthPlace());
                linkedLine(text, reg, 10, 0, a.guid());
            }
        }

        private String generationTitle(long gen) {
            return switch ((int) gen) {
                case 0 -> "Основная персона";
                case 1 -> "Родители";
                case 2 -> "Деды и бабки";
                case 3 -> "Прадеды и прабабки";
                default -> "Поколение " + gen;
            };
        }

        private void descendantsSection() throws IOException {
            section("Потомки");
            for (DescendantRow r : d.descendants()) {
                String text = r.number() + "  " + r.name() + (r.years().isEmpty() ? "" : " (" + r.years() + ")");
                linkedLine(text, reg, 10, Math.min(r.depth(), 12) * 14f, r.guid());
            }
        }

        private void peopleSection() throws IOException {
            boolean full = d.detail() == BookModel.Detail.FULL;
            peopleItem = section("Персоны");
            boolean first = true;
            for (Card c : d.cards()) {
                if (full && !first) {
                    startPage();
                } else if (!first) {
                    ensure(150);
                    y -= 14;
                }
                first = false;
                card(c, full);
            }
        }

        private void card(Card c, boolean full) throws IOException {
            personPage.put(c.guid(), page);
            indexPages.put(c.name() + "|" + c.guid(), page);
            PDOutlineItem item = new PDOutlineItem();
            item.setTitle(safe(reg, c.name()));
            item.setDestination(page);
            peopleItem.addLast(item);

            for (String line : wrap(bold, c.name(), 16, width())) {
                ensure(24);
                y -= 22;
                draw(line, bold, 16, MARGIN);
            }
            String sub = String.join("  |  ", nonEmpty(c.years(), c.gender(), c.numbers()));
            if (!sub.isEmpty()) {
                paragraph(sub, reg, 9.5f, 0);
            }
            y -= 4;

            if (c.photoKey() != null) {
                drawPhoto(c.photoKey());
            }
            if (!c.altNames().isEmpty()) {
                block("Другие имена", c.altNames());
            }
            if (!c.facts().isEmpty()) {
                block("Факты", c.facts());
            }
            if (!c.events().isEmpty()) {
                block("События", c.events());
            }
            if (!c.relatives().isEmpty()) {
                ensure(30);
                label("Семья");
                for (Relative r : c.relatives()) {
                    linkedLine(r.label() + ": " + r.text(), reg, 10, 8, r.target());
                }
            }
            if (!c.summary().isBlank()) {
                ensure(30);
                label("Краткая справка");
                paragraph(c.summary(), reg, 10, 0);
            }
            if (!c.biography().isBlank()) {
                ensure(30);
                label("Биография");
                paragraph(c.biography(), reg, 10, 0);
            }
            for (DocBlock db : c.documents()) {
                ensure(30);
                label(db.title().isBlank() ? "Документ" : "Документ: " + db.title());
                if (!db.text().isBlank()) {
                    paragraph(db.text(), reg, 10, 0);
                }
            }
            if (!c.sources().isEmpty()) {
                block("Источники", c.sources());
            }
        }

        private List<String> nonEmpty(String... values) {
            List<String> out = new ArrayList<>();
            for (String v : values) {
                if (v != null && !v.isBlank()) {
                    out.add(v);
                }
            }
            return out;
        }

        private void label(String text) throws IOException {
            y -= 8;
            ensure(18);
            y -= 14;
            draw(text, bold, 11, MARGIN);
        }

        private void block(String title, List<String> lines) throws IOException {
            ensure(36);
            label(title);
            for (String line : lines) {
                paragraph("- " + line, reg, 10, 8);
            }
        }

        private void drawPhoto(String key) throws IOException {
            byte[] jpg;
            try (InputStream in = store.open(key)) {
                jpg = BookImages.toJpeg(in, 700);
            } catch (IOException e) {
                jpg = null;
            }
            if (jpg == null) {
                return;
            }
            PDImageXObject img = PDImageXObject.createFromByteArray(doc, jpg, "photo");
            float scale = Math.min(150f / img.getWidth(), 190f / img.getHeight());
            float w = img.getWidth() * scale;
            float h = img.getHeight() * scale;
            ensure(h + 10);
            cs.drawImage(img, MARGIN, y - h, w, h);
            y -= h + 8;
        }

        private void indexSection() throws IOException {
            List<Card> sorted = new ArrayList<>(d.cards());
            sorted.sort(Comparator.comparing(Card::name, String.CASE_INSENSITIVE_ORDER));
            section("Указатель имён");
            for (Card c : sorted) {
                PDPage p = personPage.get(c.guid());
                int number = p == null ? 0 : doc.getPages().indexOf(p) + 1;
                String text = c.name() + (c.years().isEmpty() ? "" : " (" + c.years() + ")");
                ensure(14);
                y -= 14;
                draw(text, reg, 10, MARGIN);
                String num = String.valueOf(number);
                draw(num, reg, 10, PAGE.getWidth() - MARGIN - textWidth(reg, num, 10));
                links.add(new PendingLink(page, MARGIN, y - 3, width(), 13, c.guid(), null));
            }
        }

        private void aboutSection() throws IOException {
            section("О книге");
            paragraph("Книга составлена в программе Genus из данных, доступных составителю. Люди и записи, к которым у"
                    + " составителя нет доступа, в неё не попали.", reg, 10, 0);
            if (d.archivePlan() != null) {
                y -= 8;
                paragraph("К этому PDF-файлу приложен архив " + d.archivePlan().fileName() + ". Его можно открыть в панели"
                        + " вложений программы для чтения PDF или загрузить сам PDF на странице импорта Genus, чтобы"
                        + " восстановить родословную.", reg, 10, 0);
            }
        }

        private void linkedLine(String text, PDFont font, float size, float indent, UUID target) throws IOException {
            List<String> lines = wrap(font, text, size, width() - indent);
            for (int i = 0; i < lines.size(); i++) {
                ensure(size * 1.4f);
                y -= size * 1.4f;
                draw(lines.get(i), font, size, MARGIN + indent + (i == 0 ? 0 : 12));
                if (target != null) {
                    links.add(new PendingLink(page, MARGIN + indent, y - 3, textWidth(font, lines.get(i), size) + 12,
                            size + 4, target, null));
                }
            }
        }

        private void paragraph(String text, PDFont font, float size, float indent) throws IOException {
            for (String para : text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1)) {
                if (para.isBlank()) {
                    y -= size * 0.7f;
                    continue;
                }
                for (String line : wrap(font, para, size, width() - indent)) {
                    ensure(size * 1.4f);
                    y -= size * 1.4f;
                    draw(line, font, size, MARGIN + indent);
                }
            }
        }

        private List<String> wrap(PDFont font, String text, float size, float maxWidth) throws IOException {
            List<String> lines = new ArrayList<>();
            StringBuilder cur = new StringBuilder();
            for (String word : safe(font, text).split("\\s+")) {
                if (word.isEmpty()) {
                    continue;
                }
                String candidate = cur.isEmpty() ? word : cur + " " + word;
                if (textWidth(font, candidate, size) <= maxWidth) {
                    cur = new StringBuilder(candidate);
                    continue;
                }
                if (!cur.isEmpty()) {
                    lines.add(cur.toString());
                    cur = new StringBuilder();
                }
                String rest = word;
                while (textWidth(font, rest, size) > maxWidth && rest.length() > 1) {
                    int cut = rest.length() - 1;
                    while (cut > 1 && textWidth(font, rest.substring(0, cut), size) > maxWidth) {
                        cut--;
                    }
                    lines.add(rest.substring(0, cut));
                    rest = rest.substring(cut);
                }
                cur = new StringBuilder(rest);
            }
            if (!cur.isEmpty()) {
                lines.add(cur.toString());
            }
            return lines;
        }

        private float textWidth(PDFont font, String s, float size) throws IOException {
            return font.getStringWidth(safe(font, s)) / 1000f * size;
        }

        private void draw(String s, PDFont font, float size, float x) throws IOException {
            draw(s, font, size, x, y);
        }

        private void draw(String s, PDFont font, float size, float x, float yy) throws IOException {
            cs.beginText();
            cs.setFont(font, size);
            cs.newLineAtOffset(x, yy);
            cs.showText(safe(font, s));
            cs.endText();
        }

        /** Заменяет управляющие и отсутствующие в шрифте символы, иначе PDFBox выбрасывает исключение. */
        private String safe(PDFont font, String s) {
            if (s == null) {
                return "";
            }
            Map<Integer, Boolean> cache = glyphs.computeIfAbsent(font, f -> new HashMap<>());
            StringBuilder sb = new StringBuilder();
            s.codePoints().forEach(cp -> {
                if (cp == '\t' || cp == 0xA0) {
                    sb.append(' ');
                } else if (Character.isISOControl(cp)) {
                    return;
                } else if (cache.computeIfAbsent(cp, c -> hasGlyph(font, c))) {
                    sb.appendCodePoint(cp);
                } else {
                    sb.append('?');
                }
            });
            return sb.toString();
        }

        private boolean hasGlyph(PDFont font, int cp) {
            try {
                font.encode(new String(Character.toChars(cp)));
                return true;
            } catch (IOException | RuntimeException e) {
                return false;
            }
        }

        private void fillToc() throws IOException {
            try (PDPageContentStream t = new PDPageContentStream(doc, tocPage)) {
                float yy = PAGE.getHeight() - MARGIN - 22;
                t.beginText();
                t.setFont(bold, 18);
                t.newLineAtOffset(MARGIN, yy);
                t.showText("Содержание");
                t.endText();
                yy -= 14;
                for (TocEntry e : toc) {
                    yy -= 22;
                    String num = String.valueOf(doc.getPages().indexOf(e.page()) + 1);
                    t.beginText();
                    t.setFont(reg, 12);
                    t.newLineAtOffset(MARGIN, yy);
                    t.showText(safe(reg, e.title()));
                    t.endText();
                    t.beginText();
                    t.setFont(reg, 12);
                    t.newLineAtOffset(PAGE.getWidth() - MARGIN - textWidth(reg, num, 12), yy);
                    t.showText(num);
                    t.endText();
                    links.add(new PendingLink(tocPage, MARGIN, yy - 4, width(), 18, null, e.page()));
                }
            }
        }

        private void addFooters() throws IOException {
            int n = doc.getNumberOfPages();
            String title = shorten(d.title(), 60);
            for (int i = 1; i < n; i++) {
                try (PDPageContentStream f = new PDPageContentStream(doc, doc.getPage(i),
                        PDPageContentStream.AppendMode.APPEND, true, true)) {
                    String num = String.valueOf(i + 1);
                    f.beginText();
                    f.setFont(reg, 9);
                    f.newLineAtOffset((PAGE.getWidth() - textWidth(reg, num, 9)) / 2, 30);
                    f.showText(num);
                    f.endText();
                    f.beginText();
                    f.setFont(reg, 8);
                    f.newLineAtOffset(MARGIN, 30);
                    f.showText(safe(reg, title));
                    f.endText();
                }
            }
        }

        private String shorten(String s, int max) {
            return s.length() <= max ? s : s.substring(0, max - 1) + "...";
        }

        private void addLinks() {
            Map<PDPage, List<PDAnnotation>> byPage = new IdentityHashMap<>();
            for (PendingLink l : links) {
                PDPage target = l.target() == null ? l.explicitTarget() : personPage.get(l.target());
                if (target == null) {
                    continue;
                }
                PDAnnotationLink a = new PDAnnotationLink();
                a.setRectangle(new PDRectangle(l.x(), l.y(), l.w(), l.h()));
                PDBorderStyleDictionary border = new PDBorderStyleDictionary();
                border.setWidth(0);
                a.setBorderStyle(border);
                PDPageXYZDestination dest = new PDPageXYZDestination();
                dest.setPage(target);
                dest.setTop((int) PAGE.getHeight());
                PDActionGoTo action = new PDActionGoTo();
                action.setDestination(dest);
                a.setAction(action);
                byPage.computeIfAbsent(l.page(), k -> new ArrayList<>()).add(a);
            }
            byPage.forEach(PDPage::setAnnotations);
        }
    }
}
