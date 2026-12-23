package ru.mcs.genus.files;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mcs.genus.access.AccessException;
import ru.mcs.genus.access.AccessLevel;
import ru.mcs.genus.access.RecordVisibilityService;
import ru.mcs.genus.access.RecordVisibilityService.ReadContext;
import ru.mcs.genus.access.UserLookupRepository;
import ru.mcs.genus.files.AttachmentRepository.Row;
import ru.mcs.genus.files.FileStore.FileTooLargeException;
import ru.mcs.genus.files.FileStore.StoredBlob;
import ru.mcs.genus.pivot.model.MtRecord;
import ru.mcs.genus.pivot.model.PivotException;
import ru.mcs.genus.pivot.repo.RecordRepository;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Вложения записей. Читать файл можно, если читается запись, к которой он привязан; загружать, удалять и
 * назначать главным фото могут редакторы, которым запись доступна для изменения (Person только при полном доступе).
 */
@Service
public class AttachmentService {

    public record AttachmentInfo(UUID id, UUID recordGuid, String kind, String fileName, String contentType,
                                 long size, String title, String description, boolean primary, boolean hasThumb,
                                 OffsetDateTime uploadedAt) {
    }

    public record FilesPage(UUID recordGuid, String title, String objectName, boolean canEdit,
                            List<AttachmentInfo> items) {
    }

    public record FileContent(AttachmentInfo info, InputStream stream, long length, String contentType,
                              String fileName) {
    }

    private static final Set<String> EDIT_ROLES = Set.of("OWNER", "EDITOR");
    private static final Set<String> KINDS = Set.of("PHOTO", "DOCUMENT", "BOOK", "AUDIO", "OTHER");
    private static final Set<String> THUMBNAIL_TYPES = Set.of("image/jpeg", "image/png", "image/gif");
    private static final long MAX_THUMB_BYTES = 5L * 1024 * 1024;
    private static final String NOT_FOUND = "Record not found or not accessible";

    private final RecordVisibilityService visibility;
    private final RecordRepository records;
    private final UserLookupRepository users;
    private final AttachmentRepository repo;
    private final FileStore store;
    private final ThumbnailService thumbnails;
    private final long maxBytes;

    public AttachmentService(RecordVisibilityService visibility, RecordRepository records, UserLookupRepository users,
                             AttachmentRepository repo, FileStore store, ThumbnailService thumbnails,
                             @Value("${genus.files.max-bytes:209715200}") long maxBytes) {
        this.visibility = visibility;
        this.records = records;
        this.users = users;
        this.repo = repo;
        this.store = store;
        this.thumbnails = thumbnails;
        this.maxBytes = maxBytes;
    }

    @Transactional(readOnly = true)
    public FilesPage page(int orgId, UUID userId, UUID recordGuid) {
        ReadContext ctx = visibility.open(orgId, userId);
        MtRecord rec = readable(orgId, ctx, recordGuid);
        String objName = ctx.objectName(rec.getObjId());
        boolean canEdit = users.hasTreeRole(userId, EDIT_ROLES)
                && !(objName.equals("Person") && ctx.levelOf(recordGuid) != AccessLevel.FULL);
        return new FilesPage(recordGuid, rec.getName(), objName, canEdit,
                repo.listByRecord(orgId, recordGuid).stream().map(AttachmentService::info).toList());
    }

    @Transactional
    public AttachmentInfo upload(int orgId, UUID userId, UUID recordGuid, String kind, String title,
                                 String description, String fileName, String contentType, InputStream in) {
        requireWritable(orgId, userId, recordGuid);
        String type = cleanType(contentType);
        String k = kind == null || kind.isBlank() ? (type.startsWith("image/") ? "PHOTO" : "DOCUMENT")
                : kind.strip().toUpperCase(Locale.ROOT);
        if (!KINDS.contains(k)) {
            throw new PivotException("Unknown file kind: " + kind);
        }
        StoredBlob blob;
        try {
            blob = store.put(in, maxBytes);
        } catch (FileTooLargeException e) {
            throw new PivotException("File is larger than " + (maxBytes / (1024 * 1024)) + " MB");
        } catch (IOException e) {
            throw new IllegalStateException("Cannot store the file", e);
        }
        String thumbKey = null;
        try {
            if (THUMBNAIL_TYPES.contains(type)) {
                byte[] thumb;
                try (InputStream stored = store.open(blob.key())) {
                    thumb = thumbnails.create(stored);
                }
                if (thumb != null) {
                    thumbKey = store.put(new ByteArrayInputStream(thumb), MAX_THUMB_BYTES).key();
                }
            }
            UUID id = repo.insert(orgId, recordGuid, k, cleanName(fileName), type, blob.size(), blob.sha256(),
                    blob.key(), thumbKey, blankToNull(title), blankToNull(description), userId);
            return info(repo.find(orgId, id).orElseThrow());
        } catch (IOException e) {
            store.delete(blob.key());
            throw new IllegalStateException("Cannot store the thumbnail", e);
        } catch (RuntimeException e) {
            store.delete(blob.key());
            if (thumbKey != null) {
                store.delete(thumbKey);
            }
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public FileContent open(int orgId, UUID userId, UUID attachmentId, boolean thumb) {
        Row row = repo.find(orgId, attachmentId).orElseThrow(() -> new AccessException(NOT_FOUND));
        readable(orgId, visibility.open(orgId, userId), row.recordGuid());
        String key = thumb && row.thumbKey() != null ? row.thumbKey() : row.storageKey();
        boolean useThumb = key.equals(row.thumbKey());
        try {
            long length = store.size(key);
            return new FileContent(info(row), store.open(key), length, useThumb ? "image/jpeg" : row.contentType(),
                    useThumb ? "thumbnail.jpg" : row.fileName());
        } catch (IOException e) {
            throw new AccessException("File content is missing");
        }
    }

    @Transactional
    public UUID delete(int orgId, UUID userId, UUID attachmentId) {
        Row row = repo.find(orgId, attachmentId).orElseThrow(() -> new AccessException(NOT_FOUND));
        requireWritable(orgId, userId, row.recordGuid());
        repo.markDeleted(orgId, attachmentId);
        store.delete(row.storageKey());
        if (row.thumbKey() != null) {
            store.delete(row.thumbKey());
        }
        return row.recordGuid();
    }

    @Transactional
    public UUID makePrimary(int orgId, UUID userId, UUID attachmentId) {
        Row row = repo.find(orgId, attachmentId).orElseThrow(() -> new AccessException(NOT_FOUND));
        requireWritable(orgId, userId, row.recordGuid());
        if (!row.kind().equals("PHOTO")) {
            throw new PivotException("Only a photo can be the main picture");
        }
        repo.setPrimary(orgId, row.recordGuid(), attachmentId);
        return row.recordGuid();
    }

    private MtRecord readable(int orgId, ReadContext ctx, UUID recordGuid) {
        MtRecord rec = records.find(orgId, recordGuid).orElseThrow(() -> new AccessException(NOT_FOUND));
        if (!ctx.canRead(recordGuid)) {
            throw new AccessException(NOT_FOUND);
        }
        return rec;
    }

    private void requireWritable(int orgId, UUID userId, UUID recordGuid) {
        if (!users.hasTreeRole(userId, EDIT_ROLES)) {
            throw new AccessException("Editing requires the EDITOR or OWNER role");
        }
        ReadContext ctx = visibility.open(orgId, userId);
        MtRecord rec = readable(orgId, ctx, recordGuid);
        if (ctx.objectName(rec.getObjId()).equals("Person") && ctx.levelOf(recordGuid) != AccessLevel.FULL) {
            throw new AccessException("This person is shown with limited access and cannot be changed");
        }
    }

    private static AttachmentInfo info(Row r) {
        return new AttachmentInfo(r.id(), r.recordGuid(), r.kind(), r.fileName(), r.contentType(), r.size(),
                r.title(), r.description(), r.primary(), r.thumbKey() != null, r.uploadedAt());
    }

    private static String cleanName(String name) {
        String n = name == null ? "" : name.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1).strip();
        n = n.replaceAll("[\\p{Cntrl}]", "");
        if (n.isEmpty()) {
            n = "file";
        }
        return n.length() > 255 ? n.substring(0, 255) : n;
    }

    private static String cleanType(String type) {
        if (type == null || type.isBlank() || !type.matches("^[\\w.+-]+/[\\w.+-]+(;.*)?$")) {
            return "application/octet-stream";
        }
        int semi = type.indexOf(';');
        return (semi < 0 ? type : type.substring(0, semi)).strip().toLowerCase(Locale.ROOT);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
