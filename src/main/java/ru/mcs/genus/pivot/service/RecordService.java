package ru.mcs.genus.pivot.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class RecordService {

    private final MetadataRepository meta;
    private final RecordRepository records;
    private final IndexRepository indexes;
    private final RecordTypeRepository recordTypes;

    public RecordService(MetadataRepository meta, RecordRepository records, IndexRepository indexes,
                         RecordTypeRepository recordTypes) {
        this.meta = meta;
        this.records = records;
        this.indexes = indexes;
        this.recordTypes = recordTypes;
    }

    @Transactional
    public MtRecord create(int orgId, String objName, Integer rtId, String name,
                           Map<String, String> values, UUID by) {
        MtObject obj = meta.findObject(orgId, objName)
                .orElseThrow(() -> new PivotException("Unknown object: " + objName));
        List<MtField> fields = meta.fieldsOf(orgId, obj.objId());

        MtRecord r = new MtRecord();
        r.setOrgId(orgId);
        r.setGuid(UUID.randomUUID());
        r.setObjId(obj.objId());
        r.setRtId(resolveRecordType(orgId, obj.objId(), rtId));
        r.setName(name);

        applyValues(r, fields, values, false, by);
        requireFilled(r, fields);
        records.insert(r, by);
        syncIndexes(r, fields);
        return r;
    }

    @Transactional
    public MtRecord update(int orgId, UUID guid, String name, Map<String, String> values, UUID by) {
        MtRecord r = records.find(orgId, guid)
                .orElseThrow(() -> new PivotException("Record not found: " + guid));
        List<MtField> fields = meta.fieldsOf(orgId, r.getObjId());
        if (name != null) {
            r.setName(name);
        }
        applyValues(r, fields, values, true, by);
        requireFilled(r, fields);
        records.update(r, by);
        syncIndexes(r, fields);
        return r;
    }

    @Transactional(readOnly = true)
    public MtRecord get(int orgId, UUID guid) {
        return records.find(orgId, guid)
                .orElseThrow(() -> new PivotException("Record not found: " + guid));
    }

    @Transactional
    public void delete(int orgId, UUID guid, UUID by) {
        records.softDelete(orgId, guid, by);
    }

    private Integer resolveRecordType(int orgId, int objId, Integer rtId) {
        if (rtId == null) {
            return recordTypes.defaultFor(orgId, objId).orElse(null);
        }
        var rt = recordTypes.findById(orgId, rtId)
                .orElseThrow(() -> new PivotException("Unknown record type: " + rtId));
        if (rt.objId() != objId || !rt.active()) {
            throw new PivotException("Record type does not belong to this object or is inactive: " + rtId);
        }
        return rtId;
    }

    private void applyValues(MtRecord r, List<MtField> fields, Map<String, String> values,
                             boolean writeHistory, UUID by) {
        Map<String, MtField> byName = fields.stream()
                .collect(Collectors.toMap(MtField::fieldName, Function.identity()));
        for (Map.Entry<String, String> e : values.entrySet()) {
            MtField f = byName.get(e.getKey());
            if (f == null) {
                throw new PivotException("Unknown field: " + e.getKey());
            }
            String norm = ValueCodec.normalize(f, e.getValue());
            if (norm != null) {
                checkPicklist(f, norm);
                checkRecordType(r, f, norm);
            }
            String old = r.getValue(f.fieldNum());
            if (Objects.equals(old, norm)) {
                continue;
            }
            if (writeHistory) {
                indexes.addHistory(r.getOrgId(), r.getObjId(), r.getGuid(), f.fieldNum(), old, norm,
                        f.type().apiName(), by);
            }
            r.setValue(f.fieldNum(), norm);
            r.getSourcesMeta().put(String.valueOf(f.fieldNum()),
                    Map.of("source", "manual", "updated_at", OffsetDateTime.now().toString()));
        }
    }

    private void checkPicklist(MtField f, String norm) {
        if (f.type() != FieldType.PICKLIST && f.type() != FieldType.MULTIPICKLIST) {
            return;
        }
        Set<String> allowed = meta.picklistValues(f.fieldId(), f.gvsId());
        List<String> chosen = f.type() == FieldType.PICKLIST ? List.of(norm) : ValueCodec.splitMulti(norm);
        for (String c : chosen) {
            if (!allowed.contains(c)) {
                throw new PivotException("Field " + f.fieldName() + ": value '" + c + "' is not in the picklist");
            }
        }
    }

    private void checkRecordType(MtRecord r, MtField f, String norm) {
        if (r.getRtId() == null || (f.type() != FieldType.PICKLIST && f.type() != FieldType.MULTIPICKLIST)) {
            return;
        }
        Set<String> allowed = recordTypes.allowedValues(r.getRtId(), f.fieldId());
        if (allowed.isEmpty()) {
            return;
        }
        List<String> chosen = f.type() == FieldType.PICKLIST ? List.of(norm) : ValueCodec.splitMulti(norm);
        for (String c : chosen) {
            if (!allowed.contains(c)) {
                throw new PivotException("Field " + f.fieldName() + ": value '" + c
                        + "' is not allowed for this record type");
            }
        }
    }

    private void requireFilled(MtRecord r, List<MtField> fields) {
        for (MtField f : fields) {
            if (f.required() && r.getValue(f.fieldNum()) == null) {
                throw new PivotException("Field is required: " + f.fieldName());
            }
        }
    }

    private void syncIndexes(MtRecord r, List<MtField> fields) {
        List<IndexRow> all = new ArrayList<>();
        for (MtField f : fields) {
            if (!f.indexed()) {
                continue;
            }
            List<IndexRow> rows = ValueCodec.indexRows(f, r.getValue(f.fieldNum()));
            if (f.unique()) {
                for (IndexRow row : rows) {
                    if (row.subKey() == 0 && indexes.existsOther(r.getOrgId(), r.getObjId(), row, r.getGuid())) {
                        throw new PivotException("Field " + f.fieldName() + " must be unique");
                    }
                }
            }
            all.addAll(rows);
        }
        indexes.replace(r.getOrgId(), r.getObjId(), r.getGuid(), all);
    }
}
