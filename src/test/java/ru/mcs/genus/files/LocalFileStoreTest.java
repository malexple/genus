package ru.mcs.genus.files;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.mcs.genus.files.FileStore.FileTooLargeException;
import ru.mcs.genus.files.FileStore.StoredBlob;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LocalFileStoreTest {

    @TempDir
    Path dir;

    @Test
    void storesReadsAndDeletes() throws Exception {
        LocalFileStore store = new LocalFileStore(dir);
        byte[] data = "Метрическая книга".getBytes(StandardCharsets.UTF_8);
        StoredBlob blob = store.put(new ByteArrayInputStream(data), 1024);

        assertEquals(data.length, blob.size());
        assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data)), blob.sha256());
        assertEquals(data.length, store.size(blob.key()));
        try (var in = store.open(blob.key())) {
            assertArrayEquals(data, in.readAllBytes());
        }
        store.delete(blob.key());
        assertThrows(NoSuchFileException.class, () -> store.open(blob.key()));
    }

    @Test
    void rejectsTooLargeFilesAndLeavesNoTempFiles() throws IOException {
        LocalFileStore store = new LocalFileStore(dir);
        assertThrows(FileTooLargeException.class,
                () -> store.put(new ByteArrayInputStream(new byte[100]), 10));
        try (Stream<Path> files = Files.walk(dir)) {
            assertEquals(0, files.filter(Files::isRegularFile).count());
        }
    }

    @Test
    void refusesKeysOutsideTheRoot() {
        LocalFileStore store = new LocalFileStore(dir);
        assertThrows(IllegalArgumentException.class, () -> store.open("../outside"));
        assertThrows(IllegalArgumentException.class, () -> store.delete("2026/../../outside"));
        assertThrows(IllegalArgumentException.class, () -> store.size("."));
    }
}
