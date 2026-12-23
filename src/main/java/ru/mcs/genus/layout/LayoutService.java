package ru.mcs.genus.layout;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mcs.genus.access.AccessException;
import ru.mcs.genus.layout.LayoutDto.AssignmentInfo;
import ru.mcs.genus.layout.LayoutDto.Definition;
import ru.mcs.genus.layout.LayoutDto.LayoutInfo;
import ru.mcs.genus.layout.LayoutDto.RelatedList;
import ru.mcs.genus.layout.LayoutDto.Section;
import ru.mcs.genus.pivot.model.MtField;
import ru.mcs.genus.pivot.model.MtObject;
import ru.mcs.genus.pivot.model.PivotException;
import ru.mcs.genus.pivot.repo.MetadataRepository;
import ru.mcs.genus.pivot.repo.RecordTypeRepository;
import ru.mcs.genus.layout.LayoutRepository.LayoutRow;
import ru.mcs.genus.schema.AdminRepository;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Раскладки страниц. Сохранение и назначение только администратором; разрешение раскладки (resolve) доступно всем.
 * Приоритет назначения: record type важнее роли; затем запись «по умолчанию»; иначе строится стандартная раскладка.
 */
@Service
public class LayoutService {

    private static final Pattern API_NAME = Pattern.compile("^[A-Za-z][A-Za-z0-9_]{0,63}$");
    private static final Set<String> ROLES = Set.of("OWNER", "EDITOR", "VIEWER");

    private final AdminRepository admin;
    private final LayoutRepository layouts;
    private final MetadataRepository meta;
    private final RecordTypeRepository recordTypes;

    public LayoutService(AdminRepository admin, LayoutRepository layouts, MetadataRepository meta,
                         RecordTypeRepository recordTypes) {
        this.admin = admin;
        this.layouts = layouts;
        this.meta = meta;
        this.recordTypes = recordTypes;
    }

    @Transactional
    public LayoutInfo save(int orgId, UUID adminId, String objName, String name, String label, Definition def) {
        requireAdmin(adminId);
        if (name == null || !API_NAME.matcher(name).matches()) {
            throw new PivotException("Invalid layout name: " + name);
        }
        MtObject obj = object(orgId, objName);
        validate(orgId, obj, def);
        layouts.upsert(orgId, obj.objId(), name, label == null || label.isBlank() ? name : label.strip(), def);
        LayoutRow row = layouts.findByName(orgId, obj.objId(), name).orElseThrow();
        return new LayoutInfo(row.name(), row.label(), row.definition());
    }

    @Transactional(readOnly = true)
    public List<LayoutInfo> list(int orgId, UUID adminId, String objName) {
        requireAdmin(adminId);
        MtObject obj = object(orgId, objName);
        return layouts.list(orgId, obj.objId()).stream()
                .map(r -> new LayoutInfo(r.name(), r.label(), r.definition()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AssignmentInfo> assignments(int orgId, UUID adminId, String objName) {
        requireAdmin(adminId);
        return layouts.assignments(orgId, object(orgId, objName).objId());
    }

    @Transactional
    public void assign(int orgId, UUID adminId, String objName, String layoutName, String recordType, String role) {
        requireAdmin(adminId);
        MtObject obj = object(orgId, objName);
        LayoutRow layout = layouts.findByName(orgId, obj.objId(), layoutName)
                .orElseThrow(() -> new PivotException("Unknown layout: " + layoutName));
        Integer rtId = null;
        if (recordType != null && !recordType.isBlank()) {
            rtId = recordTypes.findByName(orgId, obj.objId(), recordType)
                    .orElseThrow(() -> new PivotException("Unknown record type: " + recordType)).rtId();
        }
        String r = role == null || role.isBlank() ? null : role;
        if (r != null && !ROLES.contains(r)) {
            throw new PivotException("Role must be OWNER, EDITOR or VIEWER");
        }
        layouts.assign(orgId, obj.objId(), rtId, r, layout.layoutId());
    }

    @Transactional
    public void unassign(int orgId, UUID adminId, int assignmentId) {
        requireAdmin(adminId);
        layouts.unassign(orgId, assignmentId);
    }

    @Transactional(readOnly = true)
    public Definition resolve(int orgId, String objName, Integer rtId, String role) {
        MtObject obj = object(orgId, objName);
        return layouts.resolve(orgId, obj.objId(), rtId, role).map(LayoutRow::definition)
                .orElseGet(() -> defaultDefinition(orgId, obj));
    }

    @Transactional(readOnly = true)
    public Definition defaultDefinition(int orgId, UUID adminId, String objName) {
        requireAdmin(adminId);
        return defaultDefinition(orgId, object(orgId, objName));
    }

    private Definition defaultDefinition(int orgId, MtObject obj) {
        List<MtField> fields = meta.fieldsOf(orgId, obj.objId());
        List<RelatedList> related = new ArrayList<>();
        for (LayoutRepository.InboundLookup in : layouts.inboundLookups(orgId, obj.objId())) {
            List<String> cols = meta.findObject(orgId, in.objName()).stream()
                    .flatMap(o -> meta.fieldsOf(orgId, o.objId()).stream())
                    .filter(f -> !f.fieldName().equals(in.fieldName()))
                    .limit(3)
                    .map(MtField::fieldName)
                    .toList();
            related.add(new RelatedList(in.objName(), in.fieldName(),
                    in.pluralLabel() == null ? in.objName() : in.pluralLabel(), cols));
        }
        return new Definition(List.of(new Section("Сведения", 2,
                fields.stream().map(MtField::fieldName).toList())), related);
    }

    void validate(int orgId, MtObject obj, Definition def) {
        if (def == null || def.sections() == null || def.sections().isEmpty()) {
            throw new PivotException("A layout needs at least one section");
        }
        Set<String> own = meta.fieldsOf(orgId, obj.objId()).stream().map(MtField::fieldName)
                .collect(Collectors.toSet());
        Set<String> used = new HashSet<>();
        for (Section s : def.sections()) {
            if (s.title() == null || s.title().isBlank() || s.title().length() > 255) {
                throw new PivotException("Section title must be 1..255 characters");
            }
            if (s.columns() != null && (s.columns() < 1 || s.columns() > 3)) {
                throw new PivotException("Section columns must be 1..3");
            }
            if (s.fields() == null || s.fields().isEmpty()) {
                throw new PivotException("Section '" + s.title() + "' has no fields");
            }
            for (String f : s.fields()) {
                if (!own.contains(f)) {
                    throw new PivotException("Unknown field in section '" + s.title() + "': " + f);
                }
                if (!used.add(f)) {
                    throw new PivotException("Field placed twice: " + f);
                }
            }
        }
        if (def.relatedLists() == null) {
            return;
        }
        for (RelatedList r : def.relatedLists()) {
            if (r.title() == null || r.title().isBlank()) {
                throw new PivotException("Related list needs a title");
            }
            MtObject other = meta.findObject(orgId, r.object() == null ? "" : r.object())
                    .orElseThrow(() -> new PivotException("Unknown related object: " + r.object()));
            List<MtField> otherFields = meta.fieldsOf(orgId, other.objId());
            MtField link = otherFields.stream().filter(f -> f.fieldName().equals(r.field())).findFirst()
                    .orElseThrow(() -> new PivotException("Unknown field " + r.object() + "." + r.field()));
            boolean ok = link.type() == ru.mcs.genus.pivot.model.FieldType.LOOKUP
                    && (link.referenceObjId() == null || link.referenceObjId() == obj.objId());
            if (!ok) {
                throw new PivotException(r.object() + "." + r.field() + " is not a lookup to " + obj.objName());
            }
            Set<String> names = otherFields.stream().map(MtField::fieldName).collect(Collectors.toSet());
            if (r.columns() == null || r.columns().isEmpty()) {
                throw new PivotException("Related list '" + r.title() + "' needs columns");
            }
            for (String c : r.columns()) {
                if (!names.contains(c)) {
                    throw new PivotException("Unknown column in related list '" + r.title() + "': " + c);
                }
            }
        }
    }

    private MtObject object(int orgId, String objName) {
        return meta.findObject(orgId, objName).orElseThrow(() -> new PivotException("Unknown object: " + objName));
    }

    private void requireAdmin(UUID userId) {
        if (userId == null || !admin.isAdmin(userId)) {
            throw new AccessException("Only an administrator can change layouts");
        }
    }
}
