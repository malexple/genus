package ru.mcs.genus.schema;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mcs.genus.access.AccessException;
import ru.mcs.genus.pivot.codec.ValueCodec;
import ru.mcs.genus.pivot.model.FieldType;
import ru.mcs.genus.pivot.model.IndexRow;
import ru.mcs.genus.pivot.model.MtField;
import ru.mcs.genus.pivot.model.MtObject;
import ru.mcs.genus.pivot.model.PivotException;
import ru.mcs.genus.pivot.repo.MetadataRepository;
import ru.mcs.genus.pivot.service.MetadataService;
import ru.mcs.genus.schema.SchemaDto.FieldInfo;
import ru.mcs.genus.schema.SchemaDto.FieldRequest;
import ru.mcs.genus.schema.SchemaDto.FieldUpdate;
import ru.mcs.genus.schema.SchemaDto.GlobalSetInfo;
import ru.mcs.genus.schema.SchemaDto.ObjectDetail;
import ru.mcs.genus.schema.SchemaDto.ObjectSummary;
import ru.mcs.genus.schema.SchemaDto.ValueDef;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Управление схемой (аналог Setup в Salesforce). Только администратор.
 * Стандартные объекты и поля нельзя удалять или менять им тип; у стандартных полей меняются только
 * подпись, подсказка и переводы. Тип поля после создания не меняется. Уникальность задаётся при создании.
 */
@Service
public class SchemaService {

    private static final Pattern LOCALE = Pattern.compile("^[a-z]{2}(-[A-Z]{2})?$");
    private static final Pattern API_NAME = Pattern.compile("^[A-Za-z][A-Za-z0-9_]{0,63}$");
    private static final Set<String> RESERVED_OBJECT_NAMES = Set.of("new");
    private static final int MAX_VALUES = 500;

    private final AdminRepository admin;
    private final SchemaRepository repo;
    private final MetadataService metadata;
    private final MetadataRepository meta;

    public SchemaService(AdminRepository admin, SchemaRepository repo, MetadataService metadata,
                         MetadataRepository meta) {
        this.admin = admin;
        this.repo = repo;
        this.metadata = metadata;
        this.meta = meta;
    }

    @Transactional(readOnly = true)
    public List<ObjectSummary> listObjects(int orgId, UUID adminId) {
        requireAdmin(adminId);
        return repo.listObjects(orgId);
    }

    @Transactional(readOnly = true)
    public ObjectDetail getObject(int orgId, UUID adminId, String name) {
        requireAdmin(adminId);
        ObjectSummary s = repo.findObject(orgId, name)
                .orElseThrow(() -> new PivotException("Unknown object: " + name));
        List<FieldInfo> fields = new ArrayList<>();
        for (FieldInfo f : repo.fieldInfos(orgId, s.objId())) {
            FieldType t = FieldType.fromApi(f.type());
            if (t == FieldType.PICKLIST || t == FieldType.MULTIPICKLIST) {
                Integer gvsId = f.globalValueSet() == null ? null : repo.findGvs(orgId, f.globalValueSet()).orElse(null);
                fields.add(withValues(f, repo.values(gvsId, gvsId == null ? f.fieldId() : null)));
            } else {
                fields.add(f);
            }
        }
        return new ObjectDetail(s, fields);
    }

    @Transactional
    public ObjectSummary createObject(int orgId, UUID adminId, String name, String label, String pluralLabel,
                                      String description) {
        requireAdmin(adminId);
        if (name == null || RESERVED_OBJECT_NAMES.contains(name.toLowerCase())) {
            throw new PivotException("Reserved or empty object name");
        }
        if (label == null || label.isBlank()) {
            throw new PivotException("Label is required");
        }
        metadata.createObject(orgId, name, label.strip(), blankToNull(pluralLabel), blankToNull(description));
        return repo.findObject(orgId, name).orElseThrow();
    }

    @Transactional
    public ObjectSummary updateObject(int orgId, UUID adminId, String name, String label, String pluralLabel,
                                      String description) {
        requireAdmin(adminId);
        ObjectSummary s = repo.findObject(orgId, name).orElseThrow(() -> new PivotException("Unknown object: " + name));
        if (label == null || label.isBlank()) {
            throw new PivotException("Label is required");
        }
        repo.updateObject(orgId, s.objId(), label.strip(), blankToNull(pluralLabel), blankToNull(description));
        return repo.findObject(orgId, name).orElseThrow();
    }

    @Transactional
    public FieldInfo addField(int orgId, UUID adminId, String objName, FieldRequest r) {
        requireAdmin(adminId);
        if (r.type() == null) {
            throw new PivotException("Field type is required");
        }
        if (r.label() == null || r.label().isBlank()) {
            throw new PivotException("Label is required");
        }
        Integer refId = null;
        if (r.type() == FieldType.LOOKUP) {
            MtObject ref = meta.findObject(orgId, r.referenceObject() == null ? "" : r.referenceObject())
                    .orElseThrow(() -> new PivotException("Unknown related object: " + r.referenceObject()));
            refId = ref.objId();
        }
        boolean picklist = r.type() == FieldType.PICKLIST || r.type() == FieldType.MULTIPICKLIST;
        Integer gvsId = null;
        List<String> values = cleanValues(r.picklistValues());
        if (picklist) {
            if (r.globalValueSet() != null && !r.globalValueSet().isBlank()) {
                gvsId = repo.findGvs(orgId, r.globalValueSet())
                        .orElseThrow(() -> new PivotException("Unknown global value set: " + r.globalValueSet()));
                values = List.of();
            } else if (values.isEmpty()) {
                throw new PivotException("A picklist needs values or a global value set");
            }
        } else if (!values.isEmpty() || (r.globalValueSet() != null && !r.globalValueSet().isBlank())) {
            throw new PivotException("Values are only allowed for picklist fields");
        }
        MtField f = metadata.addField(orgId, objName, r.fieldName(), r.label().strip(), r.type(), r.indexed(),
                r.unique(), r.required(), r.length(), refId, gvsId);
        if (r.helpText() != null && !r.helpText().isBlank()) {
            repo.setHelp(f.fieldId(), r.helpText().strip());
        }
        int sort = 1;
        for (String v : values) {
            repo.insertValue(orgId, null, f.fieldId(), v, sort++);
        }
        return fieldInfo(orgId, objName, r.fieldName());
    }

    @Transactional
    public FieldInfo updateField(int orgId, UUID adminId, String objName, String fieldName, FieldUpdate u) {
        requireAdmin(adminId);
        FieldInfo info = fieldInfo(orgId, objName, fieldName);
        MtField f = mtField(orgId, objName, fieldName);
        String label = u.label() == null || u.label().isBlank() ? info.label() : u.label().strip();
        String help = u.helpText() == null ? info.helpText() : blankToNull(u.helpText());
        boolean required = u.required() == null ? info.required() : u.required();
        Integer length = u.length() == null ? info.length() : u.length();
        if (!info.custom()) {
            if (required != info.required() || !java.util.Objects.equals(length, info.length())
                    || (u.indexed() != null && u.indexed() != info.indexed())) {
                throw new PivotException("Standard fields allow only label and help text changes");
            }
        }
        if (u.length() != null) {
            if (info.length() != null && u.length() < info.length() || u.length() > ValueCodec.MAX_SLOT_LENGTH) {
                throw new PivotException("Length can only grow, up to " + ValueCodec.MAX_SLOT_LENGTH);
            }
        }
        repo.updateField(info.fieldId(), label, help, required, length);
        if (u.indexed() != null && u.indexed() != info.indexed()) {
            if (f.type() == FieldType.LONGTEXT) {
                throw new PivotException("longtext cannot be indexed");
            }
            if (!u.indexed() && info.unique()) {
                throw new PivotException("A unique field must stay indexed");
            }
            repo.setIndexed(info.fieldId(), u.indexed());
            reindex(orgId, new MtField(f.fieldId(), orgId, f.objId(), f.fieldName(), label, f.type(), f.fieldNum(),
                    u.indexed(), f.unique(), required, f.referenceObjId(), f.gvsId(), length));
        }
        return fieldInfo(orgId, objName, fieldName);
    }

    @Transactional
    public void translateObject(int orgId, UUID adminId, String objName, String locale, String label,
                                String pluralLabel) {
        requireAdmin(adminId);
        requireLocale(locale);
        ObjectSummary s = repo.findObject(orgId, objName).orElseThrow(() -> new PivotException("Unknown object: " + objName));
        if (label != null && !label.isBlank()) {
            repo.upsertTranslation(orgId, "OBJECT", s.objId(), "label", locale, label.strip());
        }
        if (pluralLabel != null && !pluralLabel.isBlank()) {
            repo.upsertTranslation(orgId, "OBJECT", s.objId(), "plural_label", locale, pluralLabel.strip());
        }
    }

    @Transactional
    public void translateField(int orgId, UUID adminId, String objName, String fieldName, String locale, String label) {
        requireAdmin(adminId);
        requireLocale(locale);
        FieldInfo info = fieldInfo(orgId, objName, fieldName);
        if (label == null || label.isBlank()) {
            throw new PivotException("Label is required");
        }
        repo.upsertTranslation(orgId, "FIELD", info.fieldId(), "label", locale, label.strip());
    }

    @Transactional
    public GlobalSetInfo createGlobalValueSet(int orgId, UUID adminId, String name, String label, List<ValueDef> values) {
        requireAdmin(adminId);
        requireApiName(name);
        if (repo.findGvs(orgId, name).isPresent()) {
            throw new PivotException("Global value set already exists: " + name);
        }
        int id = repo.insertGvs(orgId, name, blankToNull(label));
        if (values != null) {
            for (ValueDef v : values) {
                insertValue(orgId, id, null, v);
            }
        }
        return repo.listGvs(orgId).stream().filter(g -> g.name().equals(name)).findFirst().orElseThrow();
    }

    @Transactional
    public void addGlobalValue(int orgId, UUID adminId, String gvsName, ValueDef value) {
        requireAdmin(adminId);
        int id = repo.findGvs(orgId, gvsName).orElseThrow(() -> new PivotException("Unknown global value set: " + gvsName));
        insertValue(orgId, id, null, value);
    }

    @Transactional
    public void addFieldValue(int orgId, UUID adminId, String objName, String fieldName, ValueDef value) {
        requireAdmin(adminId);
        FieldInfo info = fieldInfo(orgId, objName, fieldName);
        FieldType t = FieldType.fromApi(info.type());
        if (t != FieldType.PICKLIST && t != FieldType.MULTIPICKLIST) {
            throw new PivotException("Not a picklist field: " + fieldName);
        }
        if (info.globalValueSet() != null) {
            throw new PivotException("The field uses global value set " + info.globalValueSet() + "; add the value there");
        }
        insertValue(orgId, null, info.fieldId(), value);
    }

    @Transactional(readOnly = true)
    public List<GlobalSetInfo> listGlobalValueSets(int orgId, UUID adminId) {
        requireAdmin(adminId);
        return repo.listGvs(orgId);
    }

    private void insertValue(int orgId, Integer gvsId, Integer fieldId, ValueDef v) {
        String api = v.apiName() == null ? "" : v.apiName().strip();
        validateValue(api);
        if (repo.valueExists(gvsId, fieldId, api)) {
            throw new PivotException("Value already exists: " + api);
        }
        int id = repo.insertValue(orgId, gvsId, fieldId, api, repo.nextSort(gvsId, fieldId));
        if (v.labels() != null) {
            for (Map.Entry<String, String> e : v.labels().entrySet()) {
                requireLocale(e.getKey());
                if (e.getValue() != null && !e.getValue().isBlank()) {
                    repo.upsertValueTranslation(id, e.getKey(), e.getValue().strip());
                }
            }
        }
    }

    private void reindex(int orgId, MtField f) {
        repo.deleteIndexRows(orgId, f.objId(), f.fieldNum());
        if (f.indexed()) {
            for (Map.Entry<UUID, String> e : repo.scanValues(orgId, f.objId(), f.fieldNum())) {
                for (IndexRow row : ValueCodec.indexRows(f, e.getValue())) {
                    repo.insertIndexRow(orgId, f.objId(), e.getKey(), row);
                }
            }
        }
    }

    private FieldInfo fieldInfo(int orgId, String objName, String fieldName) {
        ObjectSummary s = repo.findObject(orgId, objName).orElseThrow(() -> new PivotException("Unknown object: " + objName));
        return repo.fieldInfos(orgId, s.objId()).stream()
                .filter(f -> f.name().equals(fieldName))
                .findFirst()
                .orElseThrow(() -> new PivotException("Unknown field: " + objName + "." + fieldName));
    }

    private MtField mtField(int orgId, String objName, String fieldName) {
        return metadata.fields(orgId, objName).stream()
                .filter(f -> f.fieldName().equals(fieldName))
                .findFirst()
                .orElseThrow(() -> new PivotException("Unknown field: " + objName + "." + fieldName));
    }

    private static FieldInfo withValues(FieldInfo f, List<SchemaDto.PickValue> values) {
        return new FieldInfo(f.fieldId(), f.name(), f.label(), f.type(), f.slot(), f.indexed(), f.unique(),
                f.required(), f.custom(), f.referenceObject(), f.globalValueSet(), f.length(), f.helpText(), values);
    }

    private static List<String> cleanValues(List<String> raw) {
        if (raw == null) {
            return List.of();
        }
        Set<String> out = new LinkedHashSet<>();
        for (String v : raw) {
            if (v != null && !v.isBlank()) {
                String s = v.strip();
                validateValue(s);
                out.add(s);
            }
        }
        if (out.size() > MAX_VALUES) {
            throw new PivotException("At most " + MAX_VALUES + " values");
        }
        return List.copyOf(out);
    }

    private static void validateValue(String v) {
        if (v.isEmpty() || v.length() > 255) {
            throw new PivotException("Value must be 1..255 characters");
        }
        if (v.contains(";")) {
            throw new PivotException("Value must not contain ';' (it separates multipicklist values): " + v);
        }
    }

    private static void requireLocale(String locale) {
        if (locale == null || !LOCALE.matcher(locale).matches()) {
            throw new PivotException("Invalid locale: " + locale);
        }
    }

    private static void requireApiName(String name) {
        if (name == null || !API_NAME.matcher(name).matches()) {
            throw new PivotException("Invalid api name: " + name);
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    private void requireAdmin(UUID userId) {
        if (userId == null || !admin.isAdmin(userId)) {
            throw new AccessException("Only an administrator can change the schema");
        }
    }
}
