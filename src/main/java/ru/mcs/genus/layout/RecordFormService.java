package ru.mcs.genus.layout;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mcs.genus.access.AccessException;
import ru.mcs.genus.access.AccessLevel;
import ru.mcs.genus.access.RecordVisibilityService;
import ru.mcs.genus.access.RecordVisibilityService.ReadContext;
import ru.mcs.genus.access.RecordWriteService;
import ru.mcs.genus.access.UserLookupRepository;
import ru.mcs.genus.layout.LayoutDto.Definition;
import ru.mcs.genus.layout.LayoutDto.Section;
import ru.mcs.genus.pivot.model.FieldType;
import ru.mcs.genus.pivot.model.MtRecord;
import ru.mcs.genus.pivot.model.PivotException;
import ru.mcs.genus.pivot.repo.RecordRepository;
import ru.mcs.genus.pivot.repo.RecordTypeRepository;
import ru.mcs.genus.pivot.repo.RecordTypeRepository.RecordTypeRow;
import ru.mcs.genus.schema.SchemaDto.FieldInfo;
import ru.mcs.genus.schema.SchemaDto.ObjectSummary;
import ru.mcs.genus.schema.SchemaDto.PickValue;
import ru.mcs.genus.schema.SchemaRepository;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

/** Формы создания и изменения записей по раскладке. Права проверяет RecordWriteService. */
@Service
public class RecordFormService {

    public record Option(String value, String label, boolean selected) {
    }

    public record FormField(String name, String label, String type, boolean required, String helpText,
                            String value, List<Option> options, Map<String, String> parts) {
    }

    public record FormSection(String title, int columns, List<FormField> fields) {
    }

    public record FormModel(String objectName, String objectLabel, String recordType, UUID guid,
                            List<FormSection> sections) {
    }

    public record RecordRef(String objectName, Integer rtId) {
    }

    private static final Set<String> EDIT_ROLES = Set.of("OWNER", "EDITOR");
    private static final List<String> ADDRESS_KEYS = List.of("street", "city", "region", "postalCode", "country", "lat", "lon");
    private static final List<String> NAME_FIELDS = List.of("PrimaryName", "FullText", "Title", "Name");
    private static final DateTimeFormatter LOCAL_INPUT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");
    private static final int LOOKUP_LIMIT = 500;

    private final RecordVisibilityService visibility;
    private final RecordRepository records;
    private final SchemaRepository schema;
    private final LayoutService layouts;
    private final RoleRepository roles;
    private final RecordTypeRepository recordTypes;
    private final RecordWriteService writer;
    private final UserLookupRepository users;
    private final FormRepository forms;
    private final ObjectMapper json;

    public RecordFormService(RecordVisibilityService visibility, RecordRepository records, SchemaRepository schema,
                             LayoutService layouts, RoleRepository roles, RecordTypeRepository recordTypes,
                             RecordWriteService writer, UserLookupRepository users, FormRepository forms,
                             ObjectMapper json) {
        this.visibility = visibility;
        this.records = records;
        this.schema = schema;
        this.layouts = layouts;
        this.roles = roles;
        this.recordTypes = recordTypes;
        this.writer = writer;
        this.users = users;
        this.forms = forms;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public boolean canEdit(UUID userId) {
        return users.hasTreeRole(userId, EDIT_ROLES);
    }

    @Transactional(readOnly = true)
    public Integer resolveRt(int orgId, String objName, String rtName) {
        ObjectSummary obj = object(orgId, objName);
        if (rtName == null || rtName.isBlank()) {
            return recordTypes.defaultFor(orgId, obj.objId()).orElse(null);
        }
        return recordTypes.findByName(orgId, obj.objId(), rtName)
                .orElseThrow(() -> new PivotException("Unknown record type: " + rtName)).rtId();
    }

    @Transactional(readOnly = true)
    public RecordRef recordRef(int orgId, UUID userId, UUID guid) {
        ReadContext ctx = visibility.open(orgId, userId);
        MtRecord rec = records.find(orgId, guid).orElseThrow(() -> new AccessException("Record not found or not accessible"));
        if (!ctx.canRead(guid)) {
            throw new AccessException("Record not found or not accessible");
        }
        return new RecordRef(ctx.objectName(rec.getObjId()), rec.getRtId());
    }

    @Transactional(readOnly = true)
    public FormModel form(int orgId, UUID userId, String objName, Integer rtId, UUID guid,
                          Map<String, String> values, String locale) {
        ReadContext ctx = visibility.open(orgId, userId);
        ObjectSummary obj = object(orgId, objName);
        MtRecord existing = null;
        if (guid != null) {
            existing = records.find(orgId, guid).orElseThrow(() -> new AccessException("Record not found or not accessible"));
            if (!ctx.canRead(guid)) {
                throw new AccessException("Record not found or not accessible");
            }
        }
        RecordTypeRow rt = rtId == null ? null : recordTypes.findById(orgId, rtId).orElse(null);
        Definition def = layouts.resolve(orgId, objName, rtId, roles.highestRole(userId));
        Map<String, FieldInfo> infos = infos(orgId, obj.objId());
        List<FormSection> sections = new ArrayList<>();
        for (Section s : def.sections()) {
            List<FormField> fields = new ArrayList<>();
            for (String n : s.fields()) {
                FieldInfo f = infos.get(n);
                if (f == null) {
                    continue;
                }
                String value = values != null && values.containsKey(n) ? values.get(n)
                        : existing != null ? existing.getValue(f.slot()) : null;
                fields.add(field(ctx, orgId, f, rtId, value, locale));
            }
            if (!fields.isEmpty()) {
                sections.add(new FormSection(s.title(), s.columnCount(), fields));
            }
        }
        return new FormModel(objName, obj.label(), rt == null ? null : rt.label(), guid, sections);
    }

    @Transactional(readOnly = true)
    public Map<String, String> collect(int orgId, UUID userId, String objName, Integer rtId,
                                       Map<String, String[]> params) {
        Definition def = layouts.resolve(orgId, objName, rtId, roles.highestRole(userId));
        Map<String, FieldInfo> infos = infos(orgId, object(orgId, objName).objId());
        Map<String, String> out = new LinkedHashMap<>();
        for (Section s : def.sections()) {
            for (String n : s.fields()) {
                FieldInfo f = infos.get(n);
                if (f == null) {
                    continue;
                }
                switch (FieldType.fromApi(f.type())) {
                    case MULTIPICKLIST -> out.put(n, joinNonBlank(params.get("f." + n)));
                    case ADDRESS -> out.put(n, address(params, n));
                    case DATETIME -> out.put(n, datetime(first(params, "f." + n)));
                    default -> out.put(n, first(params, "f." + n));
                }
            }
        }
        return out;
    }

    @Transactional
    public UUID create(int orgId, UUID userId, String objName, Integer rtId, Map<String, String> values) {
        ObjectSummary obj = object(orgId, objName);
        String name = deriveName(infos(orgId, obj.objId()), values);
        return writer.create(orgId, userId, objName, rtId, name == null ? obj.label() : name, values).getGuid();
    }

    @Transactional
    public void update(int orgId, UUID userId, UUID guid, String objName, Map<String, String> values) {
        ObjectSummary obj = object(orgId, objName);
        writer.update(orgId, userId, guid, deriveName(infos(orgId, obj.objId()), values), values);
    }

    @Transactional
    public void delete(int orgId, UUID userId, UUID guid) {
        writer.delete(orgId, userId, guid);
    }

    private FormField field(ReadContext ctx, int orgId, FieldInfo f, Integer rtId, String value, String locale) {
        String type = f.type();
        String shown = value == null ? "" : value;
        List<Option> options = List.of();
        Map<String, String> parts = Map.of();
        switch (FieldType.fromApi(type)) {
            case PICKLIST, MULTIPICKLIST -> options = picklist(orgId, f, rtId, value, locale);
            case BOOLEAN -> options = List.of(new Option("", "-", shown.isEmpty()),
                    new Option("true", "Да", shown.equals("true")), new Option("false", "Нет", shown.equals("false")));
            case LOOKUP -> {
                if (f.referenceObject() != null) {
                    options = lookups(ctx, orgId, f, value);
                } else {
                    type = "guid";
                }
            }
            case DATETIME -> shown = localInput(value);
            case ADDRESS -> parts = parseAddress(value);
            default -> {
            }
        }
        return new FormField(f.name(), f.label() == null ? f.name() : f.label(), type.toLowerCase(), f.required(),
                f.helpText(), shown, options, parts);
    }

    private List<Option> picklist(int orgId, FieldInfo f, Integer rtId, String value, String locale) {
        Integer gvs = f.globalValueSet() == null ? null : schema.findGvs(orgId, f.globalValueSet()).orElse(null);
        Set<String> allowed = rtId == null ? Set.of() : recordTypes.allowedValues(rtId, f.fieldId());
        boolean multi = FieldType.fromApi(f.type()) == FieldType.MULTIPICKLIST;
        Set<String> chosen = new HashSet<>();
        if (value != null && !value.isBlank()) {
            chosen.addAll(multi ? Arrays.asList(value.split(";")) : List.of(value));
        }
        List<Option> out = new ArrayList<>();
        if (!multi) {
            out.add(new Option("", "-", chosen.isEmpty()));
        }
        for (PickValue v : schema.values(gvs, gvs == null ? f.fieldId() : null)) {
            if (v.active() && (allowed.isEmpty() || allowed.contains(v.apiName()))) {
                out.add(new Option(v.apiName(), v.labels().getOrDefault(locale, v.apiName()),
                        chosen.contains(v.apiName())));
            }
        }
        return out;
    }

    private List<Option> lookups(ReadContext ctx, int orgId, FieldInfo f, String value) {
        ObjectSummary ref = object(orgId, f.referenceObject());
        boolean person = ref.name().equals("Person");
        List<Option> out = new ArrayList<>();
        out.add(new Option("", "-", value == null || value.isBlank()));
        boolean found = false;
        for (Map.Entry<UUID, String> e : forms.listNames(orgId, ref.objId(), LOOKUP_LIMIT)) {
            boolean ok = person ? ctx.levelOf(e.getKey()) == AccessLevel.FULL : ctx.canRead(e.getKey());
            if (!ok) {
                continue;
            }
            boolean selected = e.getKey().toString().equals(value);
            found |= selected;
            out.add(new Option(e.getKey().toString(), e.getValue() == null ? e.getKey().toString() : e.getValue(), selected));
        }
        if (!found && value != null && !value.isBlank()) {
            out.add(new Option(value, "(текущее значение)", true));
        }
        return out;
    }

    private String deriveName(Map<String, FieldInfo> infos, Map<String, String> values) {
        for (String n : NAME_FIELDS) {
            String v = values.get(n);
            if (v != null && !v.isBlank() && infos.containsKey(n)) {
                return v.strip();
            }
        }
        for (FieldInfo f : infos.values()) {
            String v = values.get(f.name());
            if (FieldType.fromApi(f.type()) == FieldType.TEXT && v != null && !v.isBlank()) {
                return v.strip();
            }
        }
        return null;
    }

    private Map<String, FieldInfo> infos(int orgId, int objId) {
        return schema.fieldInfos(orgId, objId).stream()
                .collect(Collectors.toMap(FieldInfo::name, f -> f, (a, b) -> a, LinkedHashMap::new));
    }

    private ObjectSummary object(int orgId, String name) {
        return schema.findObject(orgId, name).orElseThrow(() -> new PivotException("Unknown object: " + name));
    }

    private static String first(Map<String, String[]> params, String key) {
        String[] a = params.get(key);
        return a == null || a.length == 0 || a[0] == null ? "" : a[0];
    }

    private static String joinNonBlank(String[] values) {
        if (values == null) {
            return "";
        }
        return Arrays.stream(values).filter(v -> v != null && !v.isBlank()).map(String::strip)
                .collect(Collectors.joining(";"));
    }

    private static String datetime(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        try {
            return LocalDateTime.parse(raw.strip()).atZone(ZoneId.systemDefault()).toOffsetDateTime().toString();
        } catch (DateTimeParseException e) {
            throw new PivotException("Invalid date and time: " + raw);
        }
    }

    private static String localInput(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        try {
            return OffsetDateTime.parse(value).atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()
                    .format(LOCAL_INPUT);
        } catch (DateTimeParseException e) {
            return value;
        }
    }

    private String address(Map<String, String[]> params, String name) {
        Map<String, String> a = new TreeMap<>();
        for (String key : ADDRESS_KEYS) {
            String v = first(params, "f." + name + "." + key).strip();
            if (!v.isEmpty()) {
                a.put(key, v);
            }
        }
        if (a.isEmpty()) {
            return "";
        }
        try {
            return json.writeValueAsString(a);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private Map<String, String> parseAddress(String value) {
        if (value == null || value.isBlank()) {
            return Collections.emptyMap();
        }
        try {
            return json.readValue(value, new TypeReference<Map<String, String>>() {
            });
        } catch (JsonProcessingException e) {
            return Collections.emptyMap();
        }
    }
}
