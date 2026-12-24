package ru.mcs.genus.archive;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mcs.genus.access.AccessLevel;
import ru.mcs.genus.access.RecordLinkRepository;
import ru.mcs.genus.access.RecordVisibilityService;
import ru.mcs.genus.access.RecordVisibilityService.ReadContext;
import ru.mcs.genus.access.VisibilityService;
import ru.mcs.genus.archive.ArchiveModel.AttachmentLine;
import ru.mcs.genus.archive.ArchiveModel.GlobalSet;
import ru.mcs.genus.archive.ArchiveModel.Manifest;
import ru.mcs.genus.archive.ArchiveModel.RecordLine;
import ru.mcs.genus.archive.ArchiveModel.SchemaDoc;
import ru.mcs.genus.archive.ArchiveModel.SchemaField;
import ru.mcs.genus.archive.ArchiveModel.SchemaObject;
import ru.mcs.genus.files.AttachmentRepository;
import ru.mcs.genus.files.FileStore;
import ru.mcs.genus.pivot.model.FieldType;
import ru.mcs.genus.pivot.model.MtRecord;
import ru.mcs.genus.pivot.repo.RecordRepository;
import ru.mcs.genus.pivot.repo.RecordTypeRepository;
import ru.mcs.genus.schema.SchemaDto.FieldInfo;
import ru.mcs.genus.schema.SchemaDto.PickValue;
import ru.mcs.genus.schema.SchemaRepository;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Выгрузка в архив .genus. prepare() собирает данные в транзакции с проверкой прав на чтение каждой записи,
 * write() только пишет zip (без обращений к БД), поэтому его можно вызывать из потокового ответа.
 */
@Service
public class ArchiveExportService {

    public record ExportPlan(String fileName, Manifest manifest, SchemaDoc schema, List<RecordLine> records,
                             List<AttachmentLine> attachments, Map<String, String> storageKeys) {
    }

    private static final Set<String> REFERENCE_OBJECTS = Set.of("Event", "SourceDescription", "Agent", "PlaceDescription");
    private static final int CLOSURE_ROUNDS = 6;

    private final VisibilityService visibility;
    private final PersonSelectionService selection;
    private final RecordVisibilityService recordVisibility;
    private final RecordRepository records;
    private final RecordLinkRepository links;
    private final SchemaRepository schema;
    private final RecordTypeRepository recordTypes;
    private final AttachmentRepository attachmentRepo;
    private final FileStore store;
    private final ObjectMapper json;

    public ArchiveExportService(VisibilityService visibility, PersonSelectionService selection,
                                RecordVisibilityService recordVisibility, RecordRepository records,
                                RecordLinkRepository links, SchemaRepository schema,
                                RecordTypeRepository recordTypes, AttachmentRepository attachmentRepo,
                                FileStore store, ObjectMapper json) {
        this.visibility = visibility;
        this.selection = selection;
        this.recordVisibility = recordVisibility;
        this.records = records;
        this.links = links;
        this.schema = schema;
        this.recordTypes = recordTypes;
        this.attachmentRepo = attachmentRepo;
        this.store = store;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public ExportPlan prepare(int orgId, UUID userId, ExportSelection sel) {
        Map<UUID, AccessLevel> levels = visibility.visibility(orgId, userId);
        Set<UUID> persons = selection.select(orgId, levels, sel);
        ReadContext ctx = recordVisibility.open(orgId, userId);
        Collect c = new Collect(orgId, ctx);

        for (UUID p : persons) {
            c.add(p);
        }
        for (UUID p : persons) {
            for (String[] pair : new String[][]{{"Name", "Person"}, {"Fact", "Person"}, {"EventRole", "Person"}}) {
                links.findReferencing(orgId, pair[0], pair[1], p).forEach(c::add);
            }
            for (String end : List.of("Person1", "Person2")) {
                for (UUID rel : links.findReferencing(orgId, "Relationship", end, p)) {
                    MtRecord r = records.find(orgId, rel).orElse(null);
                    if (r != null && persons.contains(c.ref(r, "Person1")) && persons.contains(c.ref(r, "Person2"))) {
                        c.add(rel);
                    }
                }
            }
        }
        Set<UUID> subjects = new HashSet<>(persons);
        for (MtRecord r : c.recs.values()) {
            String obj = ctx.objectName(r.getObjId());
            if (obj.equals("Fact") || obj.equals("Name")) {
                subjects.add(r.getGuid());
            }
        }
        for (UUID s : subjects) {
            links.findReferencing(orgId, "Document", "SubjectGuid", s).forEach(c::add);
            links.findReferencing(orgId, "SourceReference", "SubjectGuid", s).forEach(c::add);
        }
        for (int round = 0; round < CLOSURE_ROUNDS && c.closeOverReferences(); round++) {
            // повторяем, пока находятся новые справочные записи (источники, места, события, агенты)
        }
        return c.build(sel);
    }

    public void write(ExportPlan plan, OutputStream out) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            putJson(zip, "manifest.json", plan.manifest());
            putJson(zip, "schema.json", plan.schema());
            putLines(zip, "data/records.ndjson", plan.records());
            putLines(zip, "data/attachments.ndjson", plan.attachments());
            for (AttachmentLine a : plan.attachments()) {
                zip.putNextEntry(new ZipEntry(a.entry()));
                try (InputStream in = store.open(plan.storageKeys().get(a.entry()))) {
                    in.transferTo(zip);
                }
                zip.closeEntry();
            }
        }
    }

    private void putJson(ZipOutputStream zip, String name, Object value) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(json.writerWithDefaultPrettyPrinter().writeValueAsBytes(value));
        zip.closeEntry();
    }

    private void putLines(ZipOutputStream zip, String name, List<?> lines) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        for (Object line : lines) {
            zip.write(json.writeValueAsBytes(line));
            zip.write('\n');
        }
        zip.closeEntry();
    }

    private final class Collect {

        final int orgId;
        final ReadContext ctx;
        final Map<UUID, MtRecord> recs = new LinkedHashMap<>();
        final Map<String, List<FieldInfo>> fieldCache = new HashMap<>();

        Collect(int orgId, ReadContext ctx) {
            this.orgId = orgId;
            this.ctx = ctx;
        }

        List<FieldInfo> fields(String objName) {
            return fieldCache.computeIfAbsent(objName,
                    n -> schema.fieldInfos(orgId, schema.findObject(orgId, n).orElseThrow().objId()));
        }

        boolean add(UUID guid) {
            if (guid == null || recs.containsKey(guid)) {
                return false;
            }
            MtRecord r = records.find(orgId, guid).orElse(null);
            if (r == null || !ctx.canRead(guid)) {
                return false;
            }
            recs.put(guid, r);
            return true;
        }

        UUID ref(MtRecord r, String fieldName) {
            for (FieldInfo f : fields(ctx.objectName(r.getObjId()))) {
                if (f.name().equals(fieldName) && r.getValue(f.slot()) != null) {
                    return parse(r.getValue(f.slot()));
                }
            }
            return null;
        }

        boolean closeOverReferences() {
            boolean changed = false;
            for (MtRecord r : new ArrayList<>(recs.values())) {
                for (FieldInfo f : fields(ctx.objectName(r.getObjId()))) {
                    String v = r.getValue(f.slot());
                    if (v == null || !FieldType.LOOKUP.apiName().equals(f.type())) {
                        continue;
                    }
                    UUID target = parse(v);
                    if (target == null || recs.containsKey(target)) {
                        continue;
                    }
                    MtRecord t = records.find(orgId, target).orElse(null);
                    if (t != null && REFERENCE_OBJECTS.contains(ctx.objectName(t.getObjId())) && add(target)) {
                        changed = true;
                    }
                }
            }
            return changed;
        }

        ExportPlan build(ExportSelection sel) {
            List<RecordLine> lines = new ArrayList<>();
            Map<String, Integer> counts = new TreeMap<>();
            Set<String> objects = new LinkedHashSet<>();
            int dropped = 0;
            for (MtRecord r : recs.values()) {
                String obj = ctx.objectName(r.getObjId());
                objects.add(obj);
                Map<String, String> values = new LinkedHashMap<>();
                for (FieldInfo f : fields(obj)) {
                    String v = r.getValue(f.slot());
                    if (v == null) {
                        continue;
                    }
                    if (FieldType.LOOKUP.apiName().equals(f.type())) {
                        UUID target = parse(v);
                        if (target == null || !recs.containsKey(target)) {
                            dropped++;
                            continue;
                        }
                    }
                    values.put(f.name(), v);
                }
                String rt = r.getRtId() == null ? null
                        : recordTypes.findById(orgId, r.getRtId()).map(RecordTypeRepository.RecordTypeRow::apiName).orElse(null);
                lines.add(new RecordLine(r.getGuid().toString(), obj, rt, r.getName(), r.isPriv(), values));
                counts.merge(obj, 1, Integer::sum);
            }

            List<AttachmentLine> attachments = new ArrayList<>();
            Map<String, String> keys = new HashMap<>();
            if (sel.files()) {
                for (UUID g : recs.keySet()) {
                    for (AttachmentRepository.Row a : attachmentRepo.listByRecord(orgId, g)) {
                        String entry = "files/" + a.id();
                        attachments.add(new AttachmentLine(a.id().toString(), g.toString(), a.kind(), a.fileName(),
                                a.contentType(), a.size(), a.sha256(), a.title(), a.description(), a.primary(), entry));
                        keys.put(entry, a.storageKey());
                    }
                }
            }

            List<SchemaObject> schemaObjects = new ArrayList<>();
            Set<String> sets = new LinkedHashSet<>();
            for (String obj : objects) {
                var summary = schema.findObject(orgId, obj).orElseThrow();
                List<SchemaField> fs = new ArrayList<>();
                for (FieldInfo f : fields(obj)) {
                    fs.add(new SchemaField(f.name(), f.label(), f.type(), f.required(), f.indexed(), f.unique(),
                            f.referenceObject(), f.globalValueSet(), f.length()));
                    if (f.globalValueSet() != null) {
                        sets.add(f.globalValueSet());
                    }
                }
                schemaObjects.add(new SchemaObject(obj, summary.label(), summary.custom(), fs));
            }
            List<GlobalSet> globalSets = new ArrayList<>();
            for (String s : sets) {
                Integer gvs = schema.findGvs(orgId, s).orElse(null);
                List<String> values = gvs == null ? List.of() : schema.values(gvs, null).stream()
                        .filter(PickValue::active).map(PickValue::apiName).toList();
                globalSets.add(new GlobalSet(s, values));
            }

            String rootName = recs.containsKey(sel.root()) ? recs.get(sel.root()).getName() : "export";
            String safe = (rootName == null ? "export" : rootName).replaceAll("[^\\p{L}\\p{N}_-]+", "_");
            String fileName = "genus-" + safe + "-" + LocalDate.now() + ".genus";
            Manifest manifest = new Manifest(ArchiveModel.FORMAT, ArchiveModel.VERSION, OffsetDateTime.now().toString(),
                    "genus", counts, attachments.size(), dropped);
            return new ExportPlan(fileName, manifest, new SchemaDoc(schemaObjects, globalSets), lines, attachments, keys);
        }

        private UUID parse(String v) {
            try {
                return UUID.fromString(v);
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }
}
