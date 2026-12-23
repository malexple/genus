package ru.mcs.genus.access;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mcs.genus.access.RecordVisibilityService.ReadContext;
import ru.mcs.genus.pivot.model.FieldType;
import ru.mcs.genus.pivot.model.MtField;
import ru.mcs.genus.pivot.model.MtObject;
import ru.mcs.genus.pivot.model.MtRecord;
import ru.mcs.genus.pivot.model.PivotException;
import ru.mcs.genus.pivot.repo.MetadataRepository;
import ru.mcs.genus.pivot.repo.RecordRepository;
import ru.mcs.genus.pivot.service.RecordService;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Запись с проверкой прав.
 * Писать могут участники архива с ролью OWNER или EDITOR. Любая ссылка (lookup) в записи должна вести на
 * доступную запись, а на Person только на полностью видимого. Изменять можно только то, что пользователь
 * читает; Person с ограниченным доступом не изменяется. Удалить Person может его автор или OWNER.
 * Инвариант для Relationship: запись не должна открывать автору новых персон, иначе это обход правил рода
 * (например, сделать закрытую ветку своим предком и увидеть всех её родственников).
 */
@Service
public class RecordWriteService {

    private static final Set<String> EDIT_ROLES = Set.of("OWNER", "EDITOR");
    private static final Set<String> OWNER_ROLES = Set.of("OWNER");
    private static final String NOT_FOUND = "Record not found or not accessible";

    private final RecordService records;
    private final RecordRepository recordRepo;
    private final MetadataRepository meta;
    private final RecordVisibilityService recordVisibility;
    private final VisibilityService visibility;
    private final RecordLinkRepository links;
    private final UserLookupRepository users;

    public RecordWriteService(RecordService records, RecordRepository recordRepo, MetadataRepository meta,
                              RecordVisibilityService recordVisibility, VisibilityService visibility,
                              RecordLinkRepository links, UserLookupRepository users) {
        this.records = records;
        this.recordRepo = recordRepo;
        this.meta = meta;
        this.recordVisibility = recordVisibility;
        this.visibility = visibility;
        this.links = links;
        this.users = users;
    }

    @Transactional
    public MtRecord create(int orgId, UUID userId, String objName, Integer rtId, String name,
                           Map<String, String> values) {
        requireEditor(userId);
        MtObject obj = meta.findObject(orgId, objName)
                .orElseThrow(() -> new PivotException("Unknown object: " + objName));
        List<MtField> fields = meta.fieldsOf(orgId, obj.objId());
        ReadContext ctx = recordVisibility.open(orgId, userId);
        checkLookups(ctx, fields, values);
        Set<UUID> before = objName.equals("Relationship") ? fullSet(orgId, userId) : null;
        MtRecord created = records.create(orgId, objName, rtId, name, values, userId);
        assertNoNewExposure(orgId, userId, before);
        return created;
    }

    @Transactional
    public MtRecord update(int orgId, UUID userId, UUID guid, String name, Map<String, String> values) {
        requireEditor(userId);
        ReadContext ctx = recordVisibility.open(orgId, userId);
        MtRecord existing = writable(orgId, ctx, guid);
        String objName = ctx.objectName(existing.getObjId());
        checkLookups(ctx, meta.fieldsOf(orgId, existing.getObjId()), values);
        Set<UUID> before = objName.equals("Relationship") ? fullSet(orgId, userId) : null;
        MtRecord updated = records.update(orgId, guid, name, values, userId);
        assertNoNewExposure(orgId, userId, before);
        return updated;
    }

    @Transactional
    public void delete(int orgId, UUID userId, UUID guid) {
        requireEditor(userId);
        ReadContext ctx = recordVisibility.open(orgId, userId);
        MtRecord existing = writable(orgId, ctx, guid);
        if (ctx.objectName(existing.getObjId()).equals("Person")) {
            boolean author = links.createdBy(orgId, guid).filter(userId::equals).isPresent();
            if (!author && !users.hasTreeRole(userId, OWNER_ROLES)) {
                throw new AccessException("Only the author or a tree owner can delete a person");
            }
            Set<UUID> relations = new HashSet<>(links.findReferencing(orgId, "Relationship", "Person1", guid));
            relations.addAll(links.findReferencing(orgId, "Relationship", "Person2", guid));
            for (UUID rel : relations) {
                records.delete(orgId, rel, userId);
            }
        }
        records.delete(orgId, guid, userId);
    }

    private MtRecord writable(int orgId, ReadContext ctx, UUID guid) {
        if (!ctx.canRead(guid)) {
            throw new AccessException(NOT_FOUND);
        }
        MtRecord rec = recordRepo.find(orgId, guid).orElseThrow(() -> new AccessException(NOT_FOUND));
        String objName = ctx.objectName(rec.getObjId());
        if (objName.equals("Person") && ctx.levelOf(guid) != AccessLevel.FULL) {
            throw new AccessException("This person is shown with limited access and cannot be changed");
        }
        if (objName.equals("Relationship")) {
            List<MtField> fields = meta.fieldsOf(orgId, rec.getObjId());
            for (String end : List.of("Person1", "Person2")) {
                UUID p = uuidValue(rec, fields, end);
                if (p == null || ctx.levelOf(p) != AccessLevel.FULL) {
                    throw new AccessException("Both ends of the relationship must be fully visible to you");
                }
            }
        }
        return rec;
    }

    private void checkLookups(ReadContext ctx, List<MtField> fields, Map<String, String> values) {
        for (MtField f : fields) {
            String raw = values.get(f.fieldName());
            if (f.type() != FieldType.LOOKUP || raw == null || raw.isBlank()) {
                continue;
            }
            UUID target;
            try {
                target = UUID.fromString(raw.strip());
            } catch (IllegalArgumentException e) {
                throw new PivotException("Field " + f.fieldName() + ": expected UUID");
            }
            AccessLevel level = ctx.levelOf(target);
            boolean ok = level != null ? level == AccessLevel.FULL : ctx.canRead(target);
            if (!ok) {
                throw new AccessException("Field " + f.fieldName() + ": referenced record not found or not accessible");
            }
        }
    }

    private void requireEditor(UUID userId) {
        if (!users.hasTreeRole(userId, EDIT_ROLES)) {
            throw new AccessException("Editing requires the EDITOR or OWNER role");
        }
    }

    private Set<UUID> fullSet(int orgId, UUID userId) {
        Set<UUID> result = new HashSet<>();
        visibility.visibility(orgId, userId).forEach((guid, level) -> {
            if (level == AccessLevel.FULL) {
                result.add(guid);
            }
        });
        return result;
    }

    private void assertNoNewExposure(int orgId, UUID userId, Set<UUID> before) {
        if (before == null) {
            return;
        }
        for (UUID guid : fullSet(orgId, userId)) {
            if (!before.contains(guid)) {
                throw new AccessException("This relationship would reveal people outside your lineage; "
                        + "request access to that branch instead");
            }
        }
    }

    private UUID uuidValue(MtRecord rec, List<MtField> fields, String fieldName) {
        for (MtField f : fields) {
            if (f.fieldName().equals(fieldName) && rec.getValue(f.fieldNum()) != null) {
                return UUID.fromString(rec.getValue(f.fieldNum()));
            }
        }
        return null;
    }
}
