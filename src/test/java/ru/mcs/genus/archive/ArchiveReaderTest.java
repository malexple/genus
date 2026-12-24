package ru.mcs.genus.archive;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ArchiveReaderTest {

    @TempDir
    Path dir;

    private final ObjectMapper json = new ObjectMapper();

    private Path zip(Map<String, String> entries) throws IOException {
        Path file = dir.resolve("a-" + System.nanoTime() + ".genus");
        try (OutputStream out = Files.newOutputStream(file); ZipOutputStream z = new ZipOutputStream(out)) {
            for (Map.Entry<String, String> e : entries.entrySet()) {
                z.putNextEntry(new ZipEntry(e.getKey()));
                z.write(e.getValue().getBytes(StandardCharsets.UTF_8));
                z.closeEntry();
            }
        }
        return file;
    }

    private Map<String, String> minimal() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("manifest.json", "{\"format\":\"genus-archive\",\"version\":1,\"createdAt\":\"x\",\"app\":\"genus\","
                + "\"counts\":{},\"attachments\":0,\"droppedLinks\":0}");
        m.put("schema.json", "{\"objects\":[],\"globalValueSets\":[]}");
        m.put("data/records.ndjson", "{\"guid\":\"g1\",\"object\":\"Person\",\"name\":\"A\",\"values\":{}}\n"
                + "{\"guid\":\"g2\",\"object\":\"Person\",\"name\":\"B\",\"values\":{}}\n");
        return m;
    }

    @Test
    void readsAValidArchive() throws IOException {
        try (ArchiveReader r = ArchiveReader.open(zip(minimal()), json)) {
            assertEquals(1, r.manifest().version());
            int[] n = {0};
            r.forEachRecord(l -> n[0]++);
            assertEquals(2, n[0]);
        }
    }

    @Test
    void rejectsPathTraversalAndUnknownEntries() throws IOException {
        Map<String, String> a = minimal();
        a.put("../evil.txt", "x");
        assertThrows(ArchiveFormatException.class, () -> ArchiveReader.open(zip(a), json));
        Map<String, String> b = minimal();
        b.put("data/other.txt", "x");
        assertThrows(ArchiveFormatException.class, () -> ArchiveReader.open(zip(b), json));
        Map<String, String> c = minimal();
        c.put("files/not-a-uuid", "x");
        assertThrows(ArchiveFormatException.class, () -> ArchiveReader.open(zip(c), json));
    }

    @Test
    void rejectsMissingRequiredEntriesAndNonZipFiles() throws IOException {
        Map<String, String> m = minimal();
        m.remove("schema.json");
        assertThrows(ArchiveFormatException.class, () -> ArchiveReader.open(zip(m), json));
        Path notZip = dir.resolve("plain.genus");
        Files.writeString(notZip, "just text");
        assertThrows(ArchiveFormatException.class, () -> ArchiveReader.open(notZip, json));
    }

    @Test
    void invalidJsonLineIsReportedWithItsNumber() throws IOException {
        Map<String, String> m = minimal();
        m.put("data/records.ndjson", "{\"guid\":\"g1\",\"object\":\"Person\"}\n{broken\n");
        try (ArchiveReader r = ArchiveReader.open(zip(m), json)) {
            ArchiveFormatException e = assertThrows(ArchiveFormatException.class, () -> r.forEachRecord(l -> {
            }));
            assertEquals(true, e.getMessage().contains("line 2"));
        }
    }

    @Test
    void limitedStreamStopsOversizedEntries() {
        var in = new ArchiveReader.LimitedInputStream(new ByteArrayInputStream(new byte[100]), 10);
        assertThrows(IOException.class, () -> in.readAllBytes());
    }
}
