package ru.mcs.genus.schema;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mcs.genus.access.AccessException;
import ru.mcs.genus.pivot.model.FieldType;
import ru.mcs.genus.pivot.model.MtField;
import ru.mcs.genus.pivot.model.MtObject;
import ru.mcs.genus.pivot.model.PivotException;
import ru.mcs.genus.pivot.repo.MetadataRepository;
import ru.mcs.genus.pivot.repo.RecordTypeRepository;
import ru.mcs.genus.pivot.repo.RecordTypeRepository.RecordTypeRow;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/** Типы записей: у каждого может быть свой набор допустимых значений picklist. Только администратор. */
@Service
public class RecordTypeService {

    private static final Pattern API_NAME = Pattern.compile("^[A-Za-z][A-Za-z0-9_]{0,63}$");

    private final AdminRepository admin;
    private final RecordTypeRepository recordTypes;
    private final MetadataRepository meta;
    private final SchemaRepository schemaRepo;

    public RecordTypeService(AdminRepository admin, RecordTypeRepository recordTypes, MetadataRepository meta,
                             SchemaRepository schemaRepo) {
        this.admin = admin;
        this.recordTypes = recordTypes;
        this.meta = meta;
        this.schemaRepo = schemaRepo;
    }

    @Transactional
    public RecordTypeRow create(int orgId, UUID adminId, String objName, String apiName, String label, boolean isDefault) {
        requireAdmin(adminId);
        if (apiName == null || !API_NAME.matcher(apiName).matches()) {
            throw new PivotException("Invalid record type name: " + apiName);
        }
        MtObject obj = object(orgId, objName);
        if (recordTypes.findByName(orgId, obj.objId(), apiName).isPresent()) {
            throw new PivotException("Record type already exists: " + apiName);
        }
        if (isDefault) {
            recordTypes.clearDefault(orgId, obj.objId());
        }
        int id = recordTypes.insert(orgId, obj.objId(), apiName, label == null || label.isBlank() ? apiName : label.strip(),
                isDefault);
        return recordTypes.findById(orgId, id).orElseThrow();
    }

    @Transactional(readOnly = true)
    public List<RecordTypeRow> list(int orgId, UUID adminId, String objName) {
        requireAdmin(adminId);
        return recordTypes.list(orgId, object(orgId, objName).objId());
    }

    /** Пустой список снимает ограничение: тогда допустимы все значения поля. */
    @Transactional
    public void setAllowedValues(int orgId, UUID adminId, String objName, String recordType, String fieldName,
                                 List<String> values) {
        requireAdmin(adminId);
        MtObject obj = object(orgId, objName);
        RecordTypeRow rt = recordTypes.findByName(orgId, obj.objId(), recordType)
                .orElseThrow(() -> new PivotException("Unknown record type: " + recordType));
        MtField f = meta.fieldsOf(orgId, obj.objId()).stream().filter(x -> x.fieldName().equals(fieldName))
                .findFirst().orElseThrow(() -> new PivotException("Unknown field: " + fieldName));
        if (f.type() != FieldType.PICKLIST && f.type() != FieldType.MULTIPICKLIST) {
            throw new PivotException("Not a picklist field: " + fieldName);
        }
        Map<String, Integer> available = recordTypes.valueIds(f.gvsId(), f.gvsId() == null ? f.fieldId() : null);
        List<Integer> ids = new ArrayList<>();
        if (values != null) {
            for (String v : values) {
                Integer id = available.get(v);
                if (id == null) {
                    throw new PivotException("Value is not in the picklist: " + v);
                }
                ids.add(id);
            }
        }
        recordTypes.replaceAllowed(rt.rtId(), f.fieldId(), ids);
    }

    private MtObject object(int orgId, String objName) {
        return meta.findObject(orgId, objName).orElseThrow(() -> new PivotException("Unknown object: " + objName));
    }

    private void requireAdmin(UUID userId) {
        if (userId == null || !admin.isAdmin(userId)) {
            throw new AccessException("Only an administrator can change record types");
        }
    }
}
