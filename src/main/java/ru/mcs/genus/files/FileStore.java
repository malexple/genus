package ru.mcs.genus.files;

import java.io.IOException;
import java.io.InputStream;

/** Хранилище содержимого файлов. Сейчас локальный диск; позже можно добавить Seafile. */
public interface FileStore {

    record StoredBlob(String key, long size, String sha256) {
    }

    class FileTooLargeException extends IOException {
        public FileTooLargeException(long maxBytes) {
            super("File is larger than " + maxBytes + " bytes");
        }
    }

    StoredBlob put(InputStream in, long maxBytes) throws IOException;

    InputStream open(String key) throws IOException;

    long size(String key) throws IOException;

    void delete(String key);
}
