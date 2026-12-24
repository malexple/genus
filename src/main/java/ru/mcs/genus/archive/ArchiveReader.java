package ru.mcs.genus.archive;

import com.fasterxml.jackson.databind.ObjectMapper;
import ru.mcs.genus.archive.ArchiveModel.AttachmentLine;
import ru.mcs.genus.archive.ArchiveModel.Manifest;
import ru.mcs.genus.archive.ArchiveModel.RecordLine;
import ru.mcs.genus.archive.ArchiveModel.SchemaDoc;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Безопасное чтение архива .genus: допустимы только известные имена записей, размеры проверяются по заголовкам и
 * контролируются при чтении, строки данных ограничены по длине.
 */
public final class ArchiveReader implements AutoCloseable {

    static final int MAX_ENTRIES = 200_000;
    static final long MAX_JSON_BYTES = 20L * 1024 * 1024;
    static final long MAX_NDJSON_BYTES = 1024L * 1024 * 1024;
    static final int MAX_LINE_BYTES = 2 * 1024 * 1024;

    private static final Set<String> FIXED = Set.of("manifest.json", "schema.json", "data/records.ndjson",
            "data/attachments.ndjson");
    private static final Pattern FILE_ENTRY = Pattern.compile(
            "^files/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$");

    private final ZipFile zip;
    private final ObjectMapper json;

    private ArchiveReader(ZipFile zip, ObjectMapper json) {
        this.zip = zip;
        this.json = json;
    }

    public static ArchiveReader open(Path file, ObjectMapper json) {
        ZipFile zip;
        try {
            zip = new ZipFile(file.toFile());
        } catch (IOException e) {
            throw new ArchiveFormatException("The file is not a valid .genus archive", e);
        }
        try {
            validate(zip);
        } catch (RuntimeException e) {
            try {
                zip.close();
            } catch (IOException ignored) {
                // закрытие после ошибки проверки
            }
            throw e;
        }
        return new ArchiveReader(zip, json);
    }

    private static void validate(ZipFile zip) {
        Set<String> seen = new HashSet<>();
        Enumeration<? extends ZipEntry> en = zip.entries();
        int count = 0;
        while (en.hasMoreElements()) {
            ZipEntry e = en.nextElement();
            String name = e.getName();
            if (++count > MAX_ENTRIES) {
                throw new ArchiveFormatException("The archive has too many entries");
            }
            if (e.isDirectory() || name.contains("..") || name.startsWith("/") || name.contains("\\")
                    || !(FIXED.contains(name) || FILE_ENTRY.matcher(name).matches())) {
                throw new ArchiveFormatException("Unexpected entry in the archive: " + name);
            }
            if (!seen.add(name)) {
                throw new ArchiveFormatException("Duplicate entry in the archive: " + name);
            }
            long size = e.getSize();
            long max = name.endsWith(".ndjson") ? MAX_NDJSON_BYTES : name.endsWith(".json") ? MAX_JSON_BYTES
                    : Long.MAX_VALUE;
            if (size < 0 || size > max) {
                throw new ArchiveFormatException("Invalid size of entry " + name);
            }
        }
        for (String required : Set.of("manifest.json", "schema.json", "data/records.ndjson")) {
            if (!seen.contains(required)) {
                throw new ArchiveFormatException("The archive is missing " + required);
            }
        }
    }

    public Manifest manifest() {
        return readJson("manifest.json", Manifest.class);
    }

    public SchemaDoc schema() {
        return readJson("schema.json", SchemaDoc.class);
    }

    public void forEachRecord(Consumer<RecordLine> consumer) {
        forEachLine("data/records.ndjson", RecordLine.class, consumer);
    }

    public void forEachAttachment(Consumer<AttachmentLine> consumer) {
        forEachLine("data/attachments.ndjson", AttachmentLine.class, consumer);
    }

    public InputStream openFile(String entry) throws IOException {
        if (!FILE_ENTRY.matcher(entry).matches()) {
            throw new ArchiveFormatException("Invalid file entry: " + entry);
        }
        ZipEntry e = zip.getEntry(entry);
        if (e == null) {
            throw new ArchiveFormatException("The archive is missing " + entry);
        }
        return new LimitedInputStream(zip.getInputStream(e), e.getSize());
    }

    private <T> T readJson(String name, Class<T> type) {
        ZipEntry e = zip.getEntry(name);
        if (e == null) {
            throw new ArchiveFormatException("The archive is missing " + name);
        }
        try (InputStream in = new LimitedInputStream(zip.getInputStream(e), e.getSize())) {
            return json.readValue(in, type);
        } catch (IOException ex) {
            throw new ArchiveFormatException("Cannot read " + name + ": " + ex.getMessage(), ex);
        }
    }

    private <T> void forEachLine(String name, Class<T> type, Consumer<T> consumer) {
        ZipEntry e = zip.getEntry(name);
        if (e == null) {
            return;
        }
        try (InputStream in = new BufferedInputStream(new LimitedInputStream(zip.getInputStream(e), e.getSize()))) {
            ByteArrayOutputStream line = new ByteArrayOutputStream();
            int lineNo = 1;
            int b;
            while ((b = in.read()) != -1) {
                if (b == '\n') {
                    emit(line, type, consumer, name, lineNo++);
                } else {
                    line.write(b);
                    if (line.size() > MAX_LINE_BYTES) {
                        throw new ArchiveFormatException("Line " + lineNo + " of " + name + " is too long");
                    }
                }
            }
            emit(line, type, consumer, name, lineNo);
        } catch (IOException ex) {
            throw new ArchiveFormatException("Cannot read " + name + ": " + ex.getMessage(), ex);
        }
    }

    private <T> void emit(ByteArrayOutputStream line, Class<T> type, Consumer<T> consumer, String name, int lineNo)
            throws IOException {
        if (line.size() == 0) {
            return;
        }
        byte[] bytes = line.toByteArray();
        line.reset();
        try {
            consumer.accept(json.readValue(bytes, type));
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new ArchiveFormatException("Invalid JSON at line " + lineNo + " of " + name, ex);
        }
    }

    @Override
    public void close() {
        try {
            zip.close();
        } catch (IOException ignored) {
            // нечего делать при закрытии
        }
    }

    /** Не даёт распаковать больше, чем заявлено в заголовке записи архива. */
    static final class LimitedInputStream extends FilterInputStream {

        private long remaining;

        LimitedInputStream(InputStream in, long limit) {
            super(in);
            this.remaining = limit;
        }

        @Override
        public int read() throws IOException {
            int b = in.read();
            if (b >= 0 && --remaining < 0) {
                throw new IOException("Entry is larger than declared");
            }
            return b;
        }

        @Override
        public int read(byte[] buf, int off, int len) throws IOException {
            int n = in.read(buf, off, len);
            if (n > 0) {
                remaining -= n;
                if (remaining < 0) {
                    throw new IOException("Entry is larger than declared");
                }
            }
            return n;
        }
    }
}
