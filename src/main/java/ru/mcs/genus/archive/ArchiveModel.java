package ru.mcs.genus.archive;

import java.util.List;
import java.util.Map;

/**
 * Формат архива .genus (zip):
 * manifest.json, schema.json, data/records.ndjson, data/attachments.ndjson, files/{id}.
 * Значения записей хранятся по именам полей, а не по номерам слотов, поэтому архив не зависит от раскладки слотов.
 */
public final class ArchiveModel {

    public static final String FORMAT = "genus-archive";
    public static final int VERSION = 1;

    private ArchiveModel() {
    }

    public record Manifest(String format, int version, String createdAt, String app, Map<String, Integer> counts,
                           int attachments, int droppedLinks) {
    }

    public record SchemaField(String name, String label, String type, boolean required, boolean indexed,
                              boolean unique, String referenceObject, String globalValueSet, Integer length) {
    }

    public record SchemaObject(String name, String label, boolean custom, List<SchemaField> fields) {
    }

    public record GlobalSet(String name, List<String> values) {
    }

    public record SchemaDoc(List<SchemaObject> objects, List<GlobalSet> globalValueSets) {
    }

    public record RecordLine(String guid, String object, String recordType, String name, boolean isPrivate,
                             Map<String, String> values) {
    }

    public record AttachmentLine(String id, String record, String kind, String fileName, String contentType,
                                 long size, String sha256, String title, String description, boolean primary,
                                 String entry) {
    }
}
