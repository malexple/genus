package ru.mcs.genus.layout;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mcs.genus.access.AccessLevel;
import ru.mcs.genus.access.RecordLinkRepository;
import ru.mcs.genus.access.RecordVisibilityService;
import ru.mcs.genus.access.RecordVisibilityService.ReadContext;
import ru.mcs.genus.layout.LayoutDto.Definition;
import ru.mcs.genus.layout.LayoutDto.RelatedList;
import ru.mcs.genus.layout.LayoutDto.Section;
import ru.mcs.genus.pivot.model.FieldType;
import ru.mcs.genus.pivot.model.MtRecord;
import ru.mcs.genus.pivot.repo.RecordRepository;
import ru.mcs.genus.pivot.repo.RecordTypeRepository;
import ru.mcs.genus.schema.SchemaDto.FieldInfo;
import ru.mcs.genus.schema.SchemaDto.ObjectSummary;
import ru.mcs.genus.schema.SchemaDto.PickValue;
import ru.mcs.genus.schema.SchemaRepository;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/** Собирает страницу записи по раскладке с учётом прав чтения. */
@Service
public class RecordPageService {

    public record Cell(String text, String href) {
    }

    public record Item(String label, Cell value) {
    }

    public record SectionView(String title, int columns, List<Item> items) {
    }

    public record RelatedView(String title, String object, String field, List<String> headers, List<List<Cell>> rows) {
    }

    public record RecordPage(UUID guid, String objectName, String objectLabel, String title, String recordType,
                             boolean limited, List<SectionView> sections, List<RelatedView> related) {
    }

    private static final int RELATED_LIMIT = 200;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

    private final RecordVisibilityService visibility;
    private final RecordRepository records;
    private final RecordLinkRepository links;
    private final SchemaRepository schema;
    private final LayoutService layouts;
    private final RoleRepository roles;
    private final RecordTypeRepository recordTypes;
    private final ObjectMapper json;

    public RecordPageService(RecordVisibilityService visibility, RecordRepository records, RecordLinkRepository links,
                             SchemaRepository schema, LayoutService layouts, RoleRepository roles,
                             RecordTypeRepository recordTypes, ObjectMapper json) {
        this.visibility = visibility;
        this.records = records;
        this.links = links;
        this.schema = schema;
        this.layouts = layouts;
        this.roles = roles;
        this.recordTypes = recordTypes;
        this.json = json;
    }

    private final class Build {
        final int orgId;
        final String locale;
        final ReadContext ctx;
        final Map<String, ObjectSummary> objects = new HashMap<>();
        final Map<String, Map<String, FieldInfo>> fields = new HashMap<>();
        final Map<String, Map<String, String>> pickLabels = new HashMap<>();

        Build(int orgId, String locale, ReadContext ctx) {
            this.orgId = orgId;
            this.locale = locale;
            this.ctx = ctx;
        }

        ObjectSummary object(String name) {
            return objects.computeIfAbsent(name, n -> schema.findObject(orgId, n).orElseThrow());
        }

        Map<String, FieldInfo> fieldsOf(String objName) {
            return fields.computeIfAbsent(objName, n -> schema.fieldInfos(orgId, object(n).objId()).stream()
                    .collect(Collectors.toMap(FieldInfo::name, f -> f, (a, b) -> a, LinkedHashMap::new)));
        }

        String pickLabel(String objName, FieldInfo f, String apiName) {
            Map<String, String> m = pickLabels.computeIfAbsent(objName + "." + f.name(), k -> {
                Integer gvs = f.globalValueSet() == null ? null : schema.findGvs(orgId, f.globalValueSet()).orElse(null);
                Map<String, String> out = new HashMap<>();
                for (PickValue v : schema.values(gvs, gvs == null ? f.fieldId() : null)) {
                    out.put(v.apiName(), v.labels().getOrDefault(locale, v.apiName()));
                }
                return out;
            });
            return m.getOrDefault(apiName, apiName);
        }

        Cell format(String objName, FieldInfo f, String raw) {
            if (raw == null || raw.isBlank()) {
                return new Cell("", null);
            }
            try {
                switch (FieldType.fromApi(f.type())) {
                    case BOOLEAN:
                        return new Cell(raw.equals("true") ? "Да" : "Нет", null);
                    case DATE:
                        return new Cell(LocalDate.parse(raw).format(DATE), null);
                    case DATETIME:
                        return new Cell(OffsetDateTime.parse(raw).format(DATE_TIME), null);
                    case PICKLIST:
                        return new Cell(pickLabel(objName, f, raw), null);
                    case MULTIPICKLIST:
                        return new Cell(java.util.Arrays.stream(raw.split(";"))
                                .map(v -> pickLabel(objName, f, v)).collect(Collectors.joining(", ")), null);
                    case LOOKUP:
                        return lookup(raw);
                    case GEOPOINT:
                        String[] p = raw.split(",");
                        return new Cell(p[0] + ", " + p[1],
                                "https://www.openstreetmap.org/?mlat=" + p[0] + "&mlon=" + p[1] + "&zoom=12");
                    case URL:
                        return new Cell(raw, raw);
                    case EMAIL:
                        return new Cell(raw, "mailto:" + raw);
                    case ADDRESS:
                        return new Cell(address(raw), null);
                    default:
                        return new Cell(raw, null);
                }
            } catch (RuntimeException e) {
                return new Cell(raw, null);
            }
        }

        Cell lookup(String raw) {
            UUID target = UUID.fromString(raw);
            if (!ctx.canRead(target)) {
                return new Cell("(скрыто)", null);
            }
            String name = records.find(orgId, target).map(MtRecord::getName).orElse(raw);
            return new Cell(name == null || name.isBlank() ? raw : name, "/records/" + target);
        }

        String address(String raw) {
            try {
                Map<String, String> a = json.readValue(raw, new TypeReference<Map<String, String>>() {
                });
                return java.util.stream.Stream.of("street", "city", "region", "postalCode", "country")
                        .map(a::get).filter(v -> v != null && !v.isBlank()).collect(Collectors.joining(", "));
            } catch (JsonProcessingException e) {
                return raw;
            }
        }
    }

    @Transactional(readOnly = true)
    public Optional<RecordPage> build(int orgId, UUID userId, UUID guid, String locale) {
        ReadContext ctx = visibility.open(orgId, userId);
        if (!ctx.canRead(guid)) {
            return Optional.empty();
        }
        MtRecord rec = records.find(orgId, guid).orElse(null);
        if (rec == null) {
            return Optional.empty();
        }
        Build b = new Build(orgId, locale, ctx);
        String objName = ctx.objectName(rec.getObjId());
        boolean limited = objName.equals("Person") && ctx.levelOf(guid) != AccessLevel.FULL;
        Definition def = layouts.resolve(orgId, objName, rec.getRtId(), roles.highestRole(userId));
        Map<String, FieldInfo> fields = b.fieldsOf(objName);

        List<SectionView> sections = new ArrayList<>();
        for (Section s : def.sections()) {
            List<Item> items = new ArrayList<>();
            for (String name : s.fields()) {
                FieldInfo f = fields.get(name);
                if (f == null || (limited && !name.equals("Gender"))) {
                    continue;
                }
                items.add(new Item(f.label() == null ? f.name() : f.label(),
                        b.format(objName, f, rec.getValue(f.slot()))));
            }
            if (!items.isEmpty()) {
                sections.add(new SectionView(s.title(), s.columnCount(), items));
            }
        }

        List<RelatedView> related = new ArrayList<>();
        if (!limited && def.relatedLists() != null) {
            for (RelatedList rl : def.relatedLists()) {
                related.add(related(b, rl, guid));
            }
        }
        String recordType = rec.getRtId() == null ? null
                : recordTypes.findById(orgId, rec.getRtId()).map(RecordTypeRepository.RecordTypeRow::label).orElse(null);
        String title = rec.getName() == null || rec.getName().isBlank() ? objName : rec.getName();
        return Optional.of(new RecordPage(guid, objName, b.object(objName).label(), title, recordType, limited,
                sections, related));
    }

    private RelatedView related(Build b, RelatedList rl, UUID guid) {
        Map<String, FieldInfo> cols = b.fieldsOf(rl.object());
        List<String> headers = rl.columns().stream()
                .map(c -> cols.get(c) == null || cols.get(c).label() == null ? c : cols.get(c).label()).toList();
        List<List<Cell>> rows = new ArrayList<>();
        for (UUID g : links.findReferencing(b.orgId, rl.object(), rl.field(), guid)) {
            if (rows.size() >= RELATED_LIMIT) {
                break;
            }
            if (!b.ctx.canRead(g)) {
                continue;
            }
            MtRecord r = records.find(b.orgId, g).orElse(null);
            if (r == null) {
                continue;
            }
            List<Cell> row = new ArrayList<>();
            for (String c : rl.columns()) {
                FieldInfo f = cols.get(c);
                row.add(f == null ? new Cell("", null) : b.format(rl.object(), f, r.getValue(f.slot())));
            }
            if (!row.isEmpty() && row.get(0).href() == null) {
                row.set(0, new Cell(row.get(0).text().isBlank() ? "открыть" : row.get(0).text(), "/records/" + g));
            }
            rows.add(row);
        }
        return new RelatedView(rl.title(), rl.object(), rl.field(), headers, rows);
    }
}
