package ru.mcs.genus.web;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.mcs.genus.access.AccessLevel;
import ru.mcs.genus.access.RecordLinkRepository;
import ru.mcs.genus.access.RecordVisibilityService;
import ru.mcs.genus.access.RecordVisibilityService.ReadContext;
import ru.mcs.genus.config.GenusProperties;
import ru.mcs.genus.pivot.model.MtField;
import ru.mcs.genus.pivot.model.MtRecord;
import ru.mcs.genus.pivot.model.PivotException;
import ru.mcs.genus.pivot.repo.MetadataRepository;
import ru.mcs.genus.pivot.repo.RecordRepository;
import ru.mcs.genus.security.GenusUserDetails;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Чтение записей: что не видно по правилам рода, отвечает 404. */
@RestController
@RequestMapping("/api")
public class RecordApiController {

    public record RecordView(UUID guid, String object, String name, Map<String, String> fields) {
    }

    private static final Map<String, String> PERSON_LINK_FIELD = Map.of(
            "Name", "Person", "Fact", "Person", "EventRole", "Person",
            "Document", "SubjectGuid", "SourceReference", "SubjectGuid");

    private final RecordVisibilityService visibility;
    private final RecordRepository records;
    private final MetadataRepository meta;
    private final RecordLinkRepository links;
    private final GenusProperties props;

    public RecordApiController(RecordVisibilityService visibility, RecordRepository records,
                               MetadataRepository meta, RecordLinkRepository links, GenusProperties props) {
        this.visibility = visibility;
        this.records = records;
        this.meta = meta;
        this.links = links;
        this.props = props;
    }

    @GetMapping("/records/{guid}")
    public ResponseEntity<RecordView> get(@PathVariable UUID guid, @AuthenticationPrincipal GenusUserDetails me) {
        int orgId = props.defaultOrgId();
        ReadContext ctx = visibility.open(orgId, me.userId());
        if (!ctx.canRead(guid)) {
            return ResponseEntity.notFound().build();
        }
        return records.find(orgId, guid)
                .map(r -> ResponseEntity.ok(view(orgId, ctx, r)))
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/persons/{guid}/records/{objName}")
    public ResponseEntity<List<RecordView>> related(@PathVariable UUID guid, @PathVariable String objName,
                                                    @AuthenticationPrincipal GenusUserDetails me) {
        String linkField = PERSON_LINK_FIELD.get(objName);
        if (linkField == null) {
            throw new PivotException("Unsupported object for person listing: " + objName);
        }
        int orgId = props.defaultOrgId();
        ReadContext ctx = visibility.open(orgId, me.userId());
        if (ctx.levelOf(guid) != AccessLevel.FULL) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(readable(orgId, ctx, links.findReferencing(orgId, objName, linkField, guid)));
    }

    /** Источники персоны: ссылки на неё, на её имена и факты, а также документы с источником. */
    @GetMapping("/persons/{guid}/sources")
    public ResponseEntity<List<RecordView>> sources(@PathVariable UUID guid,
                                                    @AuthenticationPrincipal GenusUserDetails me) {
        int orgId = props.defaultOrgId();
        ReadContext ctx = visibility.open(orgId, me.userId());
        if (ctx.levelOf(guid) != AccessLevel.FULL) {
            return ResponseEntity.notFound().build();
        }
        List<UUID> subjects = new ArrayList<>(List.of(guid));
        subjects.addAll(links.findReferencing(orgId, "Fact", "Person", guid));
        subjects.addAll(links.findReferencing(orgId, "Name", "Person", guid));
        Set<UUID> sourceGuids = new LinkedHashSet<>();
        for (UUID subject : subjects) {
            for (UUID refGuid : links.findReferencing(orgId, "SourceReference", "SubjectGuid", subject)) {
                records.find(orgId, refGuid).ifPresent(ref -> {
                    String source = valueOf(orgId, ref, "Source");
                    if (source != null) {
                        sourceGuids.add(UUID.fromString(source));
                    }
                });
            }
        }
        for (UUID docGuid : links.findReferencing(orgId, "Document", "SubjectGuid", guid)) {
            records.find(orgId, docGuid).ifPresent(doc -> {
                String source = valueOf(orgId, doc, "Source");
                if (source != null) {
                    sourceGuids.add(UUID.fromString(source));
                }
            });
        }
        return ResponseEntity.ok(readable(orgId, ctx, new ArrayList<>(sourceGuids)));
    }

    private List<RecordView> readable(int orgId, ReadContext ctx, List<UUID> guids) {
        List<RecordView> result = new ArrayList<>();
        for (UUID g : guids) {
            if (ctx.canRead(g)) {
                records.find(orgId, g).ifPresent(r -> result.add(view(orgId, ctx, r)));
            }
        }
        return result;
    }

    private String valueOf(int orgId, MtRecord rec, String fieldName) {
        for (MtField f : meta.fieldsOf(orgId, rec.getObjId())) {
            if (f.fieldName().equals(fieldName)) {
                return rec.getValue(f.fieldNum());
            }
        }
        return null;
    }

    private RecordView view(int orgId, ReadContext ctx, MtRecord rec) {
        String objName = ctx.objectName(rec.getObjId());
        boolean limited = objName.equals("Person") && ctx.levelOf(rec.getGuid()) != AccessLevel.FULL;
        Map<String, String> fields = new LinkedHashMap<>();
        for (MtField f : meta.fieldsOf(orgId, rec.getObjId())) {
            String v = rec.getValue(f.fieldNum());
            if (v != null && (!limited || f.fieldName().equals("Gender"))) {
                fields.put(f.fieldName(), v);
            }
        }
        return new RecordView(rec.getGuid(), objName, rec.getName(), fields);
    }
}
