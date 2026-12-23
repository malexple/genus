package ru.mcs.genus.pivot.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mcs.genus.pivot.model.FieldType;
import ru.mcs.genus.pivot.model.MtField;
import ru.mcs.genus.pivot.model.MtObject;
import ru.mcs.genus.pivot.model.PivotException;
import ru.mcs.genus.pivot.model.MtRecord;
import ru.mcs.genus.pivot.repo.MetadataRepository;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class MetadataService {

    private static final Pattern API_NAME = Pattern.compile("^[A-Za-z][A-Za-z0-9_]{0,63}$");

    private final MetadataRepository repo;

    public MetadataService(MetadataRepository repo) {
        this.repo = repo;
    }

    @Transactional
    public MtObject createObject(int orgId, String objName, String label, String pluralLabel, String description) {
        requireApiName(objName);
        if (repo.findObject(orgId, objName).isPresent()) {
            throw new PivotException("Object already exists: " + objName);
        }
        int id = repo.insertObject(orgId, objName, label, pluralLabel, description, true);
        return new MtObject(id, orgId, objName, label, pluralLabel, true, true);
    }

    @Transactional
    public MtField addField(int orgId, String objName, String fieldName, String label, FieldType type,
                            boolean indexed, boolean unique, boolean required, Integer length,
                            Integer referenceObjId, Integer gvsId) {
        requireApiName(fieldName);
        MtObject obj = repo.findObject(orgId, objName)
                .orElseThrow(() -> new PivotException("Unknown object: " + objName));
        List<MtField> existing = repo.fieldsOf(orgId, obj.objId());
        if (existing.stream().anyMatch(f -> f.fieldName().equals(fieldName))) {
            throw new PivotException("Field already exists: " + objName + "." + fieldName);
        }
        if (type == FieldType.LOOKUP && referenceObjId == null) {
            throw new PivotException("Lookup field requires referenceObjId");
        }
        if (type == FieldType.LONGTEXT && (indexed || unique)) {
            throw new PivotException("longtext cannot be indexed");
        }
        if (unique && !indexed) {
            indexed = true;
        }
        Set<Integer> used = existing.stream().map(MtField::fieldNum).collect(Collectors.toSet());
        int num = -1;
        for (int i = 0; i < MtRecord.SLOTS; i++) {
            if (!used.contains(i)) {
                num = i;
                break;
            }
        }
        if (num < 0) {
            throw new PivotException("No free slots on object " + objName + " (max " + MtRecord.SLOTS + ")");
        }
        MtField draft = new MtField(0, orgId, obj.objId(), fieldName, label, type, num,
                indexed, unique, required, referenceObjId, gvsId, length);
        int id = repo.insertField(draft, label);
        return new MtField(id, orgId, obj.objId(), fieldName, label, type, num,
                indexed, unique, required, referenceObjId, gvsId, length);
    }

    @Transactional(readOnly = true)
    public List<MtField> fields(int orgId, String objName) {
        MtObject obj = repo.findObject(orgId, objName)
                .orElseThrow(() -> new PivotException("Unknown object: " + objName));
        return repo.fieldsOf(orgId, obj.objId());
    }

    private static void requireApiName(String name) {
        if (name == null || !API_NAME.matcher(name).matches()) {
            throw new PivotException("Invalid api name: " + name);
        }
    }
}
