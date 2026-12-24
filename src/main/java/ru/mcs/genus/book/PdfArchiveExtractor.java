package ru.mcs.genus.book;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.RandomAccessReadBufferedFile;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentNameDictionary;
import org.apache.pdfbox.pdmodel.PDEmbeddedFilesNameTreeNode;
import org.apache.pdfbox.pdmodel.common.PDNameTreeNode;
import org.apache.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification;
import org.apache.pdfbox.pdmodel.common.filespecification.PDEmbeddedFile;
import ru.mcs.genus.archive.ArchiveFormatException;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;

/** Достаёт вложенный архив .genus из PDF-книги, чтобы загрузить его обычным импортом. */
public final class PdfArchiveExtractor {

    static final long MAX_ARCHIVE_BYTES = 1L << 30;

    private PdfArchiveExtractor() {
    }

    /** Если файл - PDF, заменяет его содержимое вложенным архивом .genus; иначе ничего не делает. */
    public static void unwrapIfPdf(Path file) {
        try {
            byte[] head = new byte[5];
            try (InputStream in = Files.newInputStream(file)) {
                if (in.readNBytes(head, 0, 5) < 5 || !new String(head, StandardCharsets.ISO_8859_1).equals("%PDF-")) {
                    return;
                }
            }
            Path tmp = Files.createTempFile(file.getParent(), "pdf-", ".genus");
            try (PDDocument doc = Loader.loadPDF(new RandomAccessReadBufferedFile(file.toFile()))) {
                PDDocumentNameDictionary names = doc.getDocumentCatalog().getNames();
                PDEmbeddedFilesNameTreeNode tree = names == null ? null : names.getEmbeddedFiles();
                PDComplexFileSpecification spec = tree == null ? null : find(tree);
                PDEmbeddedFile ef = spec == null ? null : spec.getEmbeddedFile();
                if (ef == null) {
                    throw new ArchiveFormatException("The PDF has no embedded .genus archive");
                }
                try (InputStream in = ef.createInputStream(); OutputStream out = Files.newOutputStream(tmp)) {
                    byte[] buf = new byte[8192];
                    long total = 0;
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        total += n;
                        if (total > MAX_ARCHIVE_BYTES) {
                            throw new ArchiveFormatException("The embedded archive is too large");
                        }
                        out.write(buf, 0, n);
                    }
                }
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(tmp);
            }
        } catch (IOException e) {
            throw new ArchiveFormatException("Cannot read the PDF: " + e.getMessage(), e);
        }
    }

    private static PDComplexFileSpecification find(PDNameTreeNode<PDComplexFileSpecification> node) throws IOException {
        Map<String, PDComplexFileSpecification> names = node.getNames();
        if (names != null) {
            for (Map.Entry<String, PDComplexFileSpecification> e : names.entrySet()) {
                if (e.getKey().toLowerCase().endsWith(".genus")) {
                    return e.getValue();
                }
            }
        }
        List<PDNameTreeNode<PDComplexFileSpecification>> kids = node.getKids();
        if (kids != null) {
            for (PDNameTreeNode<PDComplexFileSpecification> kid : kids) {
                PDComplexFileSpecification found = find(kid);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
