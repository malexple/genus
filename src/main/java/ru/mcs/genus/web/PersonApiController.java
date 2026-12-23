package ru.mcs.genus.web;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.mcs.genus.access.AccessLevel;
import ru.mcs.genus.access.PersonDirectoryRepository;
import ru.mcs.genus.access.VisibilityService;
import ru.mcs.genus.config.GenusProperties;
import ru.mcs.genus.pivot.model.MtField;
import ru.mcs.genus.pivot.model.MtObject;
import ru.mcs.genus.pivot.model.MtRecord;
import ru.mcs.genus.pivot.repo.MetadataRepository;
import ru.mcs.genus.pivot.repo.RecordRepository;
import ru.mcs.genus.security.GenusUserDetails;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Чтение персон только в пределах видимости пользователя. Скрытые записи отвечают 404. */
@RestController
@RequestMapping("/api/persons")
public class PersonApiController {

    public record PersonSummary(UUID guid, String name, AccessLevel level) {
    }

    public record PersonView(UUID guid, String name, AccessLevel level, Map<String, String> fields) {
    }

    private final VisibilityService visibility;
    private final PersonDirectoryRepository directory;
    private final MetadataRepository meta;
    private final RecordRepository records;
    private final GenusProperties props;

    public PersonApiController(VisibilityService visibility, PersonDirectoryRepository directory,
                               MetadataRepository meta, RecordRepository records, GenusProperties props) {
        this.visibility = visibility;
        this.directory = directory;
        this.meta = meta;
        this.records = records;
        this.props = props;
    }

    @GetMapping
    public List<PersonSummary> list(@AuthenticationPrincipal GenusUserDetails me) {
        int orgId = props.defaultOrgId();
        MtObject person = meta.findObject(orgId, "Person").orElseThrow();
        Map<UUID, AccessLevel> levels = visibility.visibility(orgId, me.userId());
        Map<UUID, String> names = directory.names(orgId, person.objId(), new ArrayList<>(levels.keySet()));
        List<PersonSummary> result = new ArrayList<>();
        for (Map.Entry<UUID, String> e : names.entrySet()) {
            result.add(new PersonSummary(e.getKey(), e.getValue(), levels.get(e.getKey())));
        }
        result.sort(Comparator.comparing(PersonSummary::name, Comparator.nullsLast(String::compareToIgnoreCase)));
        return result;
    }

    @GetMapping("/{guid}")
    public ResponseEntity<PersonView> get(@PathVariable UUID guid, @AuthenticationPrincipal GenusUserDetails me) {
        int orgId = props.defaultOrgId();
        AccessLevel level = visibility.visibility(orgId, me.userId()).get(guid);
        if (level == null) {
            return ResponseEntity.notFound().build();
        }
        MtObject person = meta.findObject(orgId, "Person").orElseThrow();
        MtRecord rec = records.find(orgId, guid).orElse(null);
        if (rec == null || rec.getObjId() != person.objId()) {
            return ResponseEntity.notFound().build();
        }
        Map<String, String> fields = new LinkedHashMap<>();
        for (MtField f : meta.fieldsOf(orgId, person.objId())) {
            boolean allowed = level == AccessLevel.FULL || f.fieldName().equals("Gender");
            if (allowed && rec.getValue(f.fieldNum()) != null) {
                fields.put(f.fieldName(), rec.getValue(f.fieldNum()));
            }
        }
        return ResponseEntity.ok(new PersonView(guid, rec.getName(), level, fields));
    }
}
