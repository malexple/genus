package ru.mcs.genus.archive;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mcs.genus.access.AccessException;
import ru.mcs.genus.access.UserLookupRepository;
import ru.mcs.genus.archive.ArchiveModel.AttachmentLine;
import ru.mcs.genus.archive.ArchiveModel.Manifest;
import ru.mcs.genus.archive.ArchiveModel.RecordLine;
import ru.mcs.genus.archive.ArchiveModel.SchemaDoc;
import ru.mcs.genus.archive.ArchiveModel.SchemaField;
import ru.mcs.genus.archive.ArchiveModel.SchemaObject;
import ru.mcs.genus.files.AttachmentService;
import ru.mcs.genus.files.AttachmentService.AttachmentInfo;
import ru.mcs.genus.pivot.codec.ValueCodec;
import ru.mcs.genus.pivot.model.FieldType;
import ru.mcs.genus.pivot.model.IndexRow;
import ru.mcs.genus.pivot.model.MtField;
import ru.mcs.genus.pivot.model.MtObject;
import ru.mcs.genus.pivot.model.MtRecord;
import ru.mcs.genus.pivot.model.PivotException;
import ru.mcs.genus.pivot.repo.IndexRepository;
import ru.mcs.genus.pivot.repo.MetadataRepository;
import ru.mcs.genus.pivot.repo.RecordRepository;
import ru.mcs.genus.pivot.repo.RecordTypeRepository;
import ru.mcs.genus.schema.AdminRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Импорт архива .genus. COPY: все записи получают новые guid, связи переносятся; RESTORE (только администратор):
 * guid сохраняются, существующие guid считаются конфликтом. Сначала выполняется полная проверка, запись начинается
 * только если ошибок нет. Импортированные персоны принадлежат импортёру (автор), поэтому он их видит.
 */
@Service
public class ArchiveImportService {

    public enum Mode {
        COPY, RESTORE
    }

    public record Summary(Map<String, Integer> byObject, int attachments, List<String> warnings,
                          List<String> errors, String createdAt) {
        public boolean ok() {
            return errors.isEmpty();
        }
    }

    private static final Set<String> EDIT_ROLES = Set.of("OWNER", "EDITOR");
    private static final int MAX_ERRORS = 50;

    private record ObjInfo(MtObject obj, List<MtField> fields, Map<String, MtField> byName) {
    }

    private record Prepared(MtRecord rec, List<MtField> fields, UUID guid) {
    }

    private record Plan(List<Prepared> items, List<AttachmentLine> attachments, Map<String, UUID> guidMap,
                        Summary summary) {
    }

    private final MetadataRepository meta;
    private final RecordRepository records;
    private final IndexRepository indexes;
    private final RecordTypeRepository recordTypes;
    private final AttachmentService attachments;
    private final AdminRepository admins;
    private final UserLookupRepository users;
    private final ImportRepository importRepo;
    private final ObjectMapper json;

    public ArchiveImportService(MetadataRepository meta, RecordRepository records, IndexRepository indexes,
                                RecordTypeRepository recordTypes, AttachmentService attachments,
                                AdminRepository admins, UserLookupRepository users, ImportRepository importRepo,
                                ObjectMapper json) {
        this.meta = meta;
        this.records = records;
        this.indexes = indexes;
        this.recordTypes = recordTypes;
        this.attachments = attachments;
        this.admins = admins;
        this.users = users;
        this.importRepo = importRepo;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public Summary preview(int orgId, UUID userId, Path file, Mode mode) {
        try (ArchiveReader ar = ArchiveReader.open(file, json)) {
            return validate(orgId, userId, ar, mode).summary();
        }
    }

    @Transactional
    public Summary run(int orgId, UUID userId, Path file, Mode mode) {
        try (ArchiveReader ar = ArchiveReader.open(file, json)) {
            Plan plan = validate(orgId, userId, ar, mode);
            if (!plan.summary().ok()) {
                throw new ImportException(plan.summary().errors());
            }
            for (Prepared p : plan.items()) {
                insert(orgId, userId, p);
            }
            importAttachments(orgId, userId, ar, plan);
            return plan.summary();
        }
    }

    private Plan validate(int orgId, UUID userId, ArchiveReader ar, Mode mode) {
        if (!users.hasTreeRole(userId, EDIT_ROLES)) {
            throw new AccessException("Importing requires the EDITOR or OWNER role");
        }
        if (mode == Mode.RESTORE && !admins.isAdmin(userId)) {
            throw new AccessException("Only an administrator can restore an archive with its original ids");
        }
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        Manifest manifest = ar.manifest();
        if (!ArchiveModel.FORMAT.equals(manifest.format()) || manifest.version() != ArchiveModel.VERSION) {
            errors.add("Unsupported archive format or version: " + manifest.format() + " v" + manifest.version());
            return new Plan(List.of(), List.of(), Map.of(), new Summary(Map.of(), 0, warnings, errors, manifest.createdAt()));
        }
        checkSchema(orgId, ar.schema(), errors);

        List<RecordLine> lines = new ArrayList<>();
        ar.forEachRecord(lines::add);
        Map<String, UUID> guidMap = new HashMap<>();
        for (int i = 0; i < lines.size(); i++) {
            String raw = lines.get(i).guid() == null ? "" : lines.get(i).guid().strip().toLowerCase(Locale.ROOT);
            UUID original;
            try {
                original = UUID.fromString(raw);
            } catch (IllegalArgumentException e) {
                addError(errors, "Record " + (i + 1) + ": invalid guid");
                continue;
            }
            if (guidMap.containsKey(raw)) {
                addError(errors, "Record " + (i + 1) + ": duplicate guid " + raw);
                continue;
            }
            if (mode == Mode.RESTORE && importRepo.guidExists(orgId, original)) {
                addError(errors, "Record " + (i + 1) + ": guid already exists " + raw);
            }
            guidMap.put(raw, mode == Mode.COPY ? UUID.randomUUID() : original);
        }

        Map<String, ObjInfo> objects = new HashMap<>();
        Map<Integer, Set<String>> picklists = new HashMap<>();
        int[] dropped = {0};
        List<Prepared> items = new ArrayList<>();
        Map<String, Integer> byObject = new TreeMap<>();
        for (int i = 0; i < lines.size(); i++) {
            RecordLine line = lines.get(i);
            String raw = line.guid() == null ? "" : line.guid().strip().toLowerCase(Locale.ROOT);
            UUID guid = guidMap.get(raw);
            if (guid == null) {
                continue;
            }
            try {
                items.add(prepare(orgId, line, guid, guidMap, objects, picklists, dropped, warnings));
                byObject.merge(line.object(), 1, Integer::sum);
            } catch (PivotException e) {
                addError(errors, "Record " + (i + 1) + " (" + line.object() + "): " + e.getMessage());
            }
        }
        if (dropped[0] > 0) {
            warnings.add(dropped[0] + " link(s) to records outside the archive were skipped");
        }

        List<AttachmentLine> atts = new ArrayList<>();
        ar.forEachAttachment(a -> {
            if (a.record() != null && guidMap.containsKey(a.record().strip().toLowerCase(Locale.ROOT))) {
                atts.add(a);
            } else {
                warnings.add("Attachment " + a.fileName() + " refers to a record outside the archive and was skipped");
            }
        });
        return new Plan(items, atts, guidMap, new Summary(byObject, atts.size(), warnings, errors, manifest.createdAt()));
    }

    private void checkSchema(int orgId, SchemaDoc doc, List<String> errors) {
        if (doc == null || doc.objects() == null) {
            return;
        }
        for (SchemaObject so : doc.objects()) {
            MtObject obj = meta.findObject(orgId, so.name()).orElse(null);
            if (obj == null) {
                addError(errors, "Unknown object in this installation: " + so.name());
                continue;
            }
            Map<String, MtField> target = new HashMap<>();
            meta.fieldsOf(orgId, obj.objId()).forEach(f -> target.put(f.fieldName(), f));
            for (SchemaField sf : so.fields()) {
                MtField f = target.get(sf.name());
                if (f != null && !f.type().apiName().equals(sf.type())) {
                    addError(errors, "Field type differs: " + so.name() + "." + sf.name() + " is " + sf.type()
                            + " in the archive and " + f.type().apiName() + " here");
                }
            }
        }
    }

    private Prepared prepare(int orgId, RecordLine line, UUID guid, Map<String, UUID> guidMap,
                             Map<String, ObjInfo> objects, Map<Integer, Set<String>> picklists, int[] dropped,
                             List<String> warnings) {
        ObjInfo oi = objects.get(line.object());
        if (oi == null) {
            MtObject obj = meta.findObject(orgId, line.object() == null ? "" : line.object())
                    .orElseThrow(() -> new PivotException("Unknown object: " + line.object()));
            List<MtField> fields = meta.fieldsOf(orgId, obj.objId());
            Map<String, MtField> byName = new HashMap<>();
            fields.forEach(f -> byName.put(f.fieldName(), f));
            oi = new ObjInfo(obj, fields, byName);
            objects.put(line.object(), oi);
        }
        MtRecord r = new MtRecord();
        r.setOrgId(orgId);
        r.setGuid(guid);
        r.setObjId(oi.obj().objId());
        r.setName(line.name());
        r.setPriv(line.isPrivate());
        if (line.recordType() != null && !line.recordType().isBlank()) {
            var rt = recordTypes.findByName(orgId, oi.obj().objId(), line.recordType());
            if (rt.isPresent()) {
                r.setRtId(rt.get().rtId());
            } else {
                String w = "Unknown record type ignored: " + line.object() + "/" + line.recordType();
                if (!warnings.contains(w)) {
                    warnings.add(w);
                }
            }
        }
        Map<String, String> values = line.values() == null ? Map.of() : line.values();
        for (Map.Entry<String, String> e : values.entrySet()) {
            MtField f = oi.byName().get(e.getKey());
            if (f == null) {
                throw new PivotException("Unknown field: " + line.object() + "." + e.getKey());
            }
            String raw = e.getValue();
            if (f.type() == FieldType.LOOKUP && raw != null && !raw.isBlank()) {
                UUID mapped = guidMap.get(raw.strip().toLowerCase(Locale.ROOT));
                if (mapped == null) {
                    dropped[0]++;
                    continue;
                }
                raw = mapped.toString();
            }
            String norm = ValueCodec.normalize(f, raw);
            if (norm == null) {
                continue;
            }
            checkPicklist(orgId, f, norm, picklists);
            r.setValue(f.fieldNum(), norm);
        }
        for (MtField f : oi.fields()) {
            if (f.required() && r.getValue(f.fieldNum()) == null) {
                throw new PivotException("Field is required: " + f.fieldName());
            }
        }
        return new Prepared(r, oi.fields(), guid);
    }

    private void checkPicklist(int orgId, MtField f, String norm, Map<Integer, Set<String>> cache) {
        if (f.type() != FieldType.PICKLIST && f.type() != FieldType.MULTIPICKLIST) {
            return;
        }
        Set<String> allowed = cache.computeIfAbsent(f.fieldId(), id -> meta.picklistValues(f.fieldId(), f.gvsId()));
        List<String> chosen = f.type() == FieldType.PICKLIST ? List.of(norm) : ValueCodec.splitMulti(norm);
        for (String c : chosen) {
            if (!allowed.contains(c)) {
                throw new PivotException("Field " + f.fieldName() + ": value '" + c + "' is not in the picklist");
            }
        }
    }

    private void insert(int orgId, UUID userId, Prepared p) {
        MtRecord r = p.rec();
        records.insert(r, userId);
        List<IndexRow> all = new ArrayList<>();
        for (MtField f : p.fields()) {
            if (!f.indexed()) {
                continue;
            }
            List<IndexRow> rows = ValueCodec.indexRows(f, r.getValue(f.fieldNum()));
            if (f.unique()) {
                for (IndexRow row : rows) {
                    if (row.subKey() == 0 && indexes.existsOther(orgId, r.getObjId(), row, r.getGuid())) {
                        throw new PivotException("Field " + f.fieldName() + " must be unique: value already exists");
                    }
                }
            }
            all.addAll(rows);
        }
        indexes.replace(orgId, r.getObjId(), r.getGuid(), all);
    }

    private void importAttachments(int orgId, UUID userId, ArchiveReader ar, Plan plan) {
        List<UUID> created = new ArrayList<>();
        try {
            for (AttachmentLine a : plan.attachments()) {
                UUID record = plan.guidMap().get(a.record().strip().toLowerCase(Locale.ROOT));
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                AttachmentInfo info;
                try (InputStream raw = ar.openFile(a.entry()); DigestInputStream in = new DigestInputStream(raw, md)) {
                    info = attachments.upload(orgId, userId, record, a.kind(), a.title(), a.description(),
                            a.fileName(), a.contentType(), in);
                }
                created.add(info.id());
                if (a.sha256() == null || !HexFormat.of().formatHex(md.digest()).equalsIgnoreCase(a.sha256())) {
                    throw new ImportException(List.of("Checksum mismatch for file " + a.fileName()));
                }
                if (a.primary() && "PHOTO".equals(info.kind())) {
                    attachments.makePrimary(orgId, userId, info.id());
                }
            }
        } catch (IOException | NoSuchAlgorithmException | RuntimeException e) {
            for (UUID id : created) {
                try {
                    attachments.delete(orgId, userId, id);
                } catch (RuntimeException ignored) {
                    // очистка файлов после неудачного импорта не должна скрывать исходную ошибку
                }
            }
            if (e instanceof RuntimeException re) {
                throw re;
            }
            throw new ImportException(List.of("Cannot import files: " + e.getMessage()));
        }
    }

    private static void addError(List<String> errors, String message) {
        if (errors.size() < MAX_ERRORS) {
            errors.add(message);
        } else if (errors.size() == MAX_ERRORS) {
            errors.add("... more errors omitted");
        }
    }
}
