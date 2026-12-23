package ru.mcs.genus.web;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.mcs.genus.config.GenusProperties;
import ru.mcs.genus.layout.LayoutDto.AssignmentInfo;
import ru.mcs.genus.layout.LayoutDto.Definition;
import ru.mcs.genus.layout.LayoutDto.LayoutInfo;
import ru.mcs.genus.layout.LayoutService;
import ru.mcs.genus.pivot.repo.RecordTypeRepository.RecordTypeRow;
import ru.mcs.genus.schema.RecordTypeService;
import ru.mcs.genus.security.GenusUserDetails;

import java.util.List;

/** Администрирование типов записей и раскладок. Защищено правилом /api/schema/** (только администратор). */
@RestController
@RequestMapping("/api/schema/objects/{object}")
public class LayoutApiController {

    public record RecordTypeRequest(String apiName, String label, boolean isDefault) {
    }

    public record AllowedValuesRequest(List<String> values) {
    }

    public record LayoutRequest(String name, String label, Definition definition) {
    }

    public record AssignmentRequest(String layout, String recordType, String role) {
    }

    private final RecordTypeService recordTypes;
    private final LayoutService layouts;
    private final GenusProperties props;

    public LayoutApiController(RecordTypeService recordTypes, LayoutService layouts, GenusProperties props) {
        this.recordTypes = recordTypes;
        this.layouts = layouts;
        this.props = props;
    }

    private int org() {
        return props.defaultOrgId();
    }

    @GetMapping("/record-types")
    public List<RecordTypeRow> recordTypes(@PathVariable String object, @AuthenticationPrincipal GenusUserDetails me) {
        return recordTypes.list(org(), me.userId(), object);
    }

    @PostMapping("/record-types")
    public RecordTypeRow createRecordType(@PathVariable String object, @RequestBody RecordTypeRequest r,
                                          @AuthenticationPrincipal GenusUserDetails me) {
        return recordTypes.create(org(), me.userId(), object, r.apiName(), r.label(), r.isDefault());
    }

    @PutMapping("/record-types/{recordType}/fields/{field}/values")
    public void allowedValues(@PathVariable String object, @PathVariable String recordType, @PathVariable String field,
                              @RequestBody AllowedValuesRequest r, @AuthenticationPrincipal GenusUserDetails me) {
        recordTypes.setAllowedValues(org(), me.userId(), object, recordType, field, r.values());
    }

    @GetMapping("/layouts")
    public List<LayoutInfo> layouts(@PathVariable String object, @AuthenticationPrincipal GenusUserDetails me) {
        return layouts.list(org(), me.userId(), object);
    }

    @GetMapping("/layouts/default")
    public Definition defaultLayout(@PathVariable String object, @AuthenticationPrincipal GenusUserDetails me) {
        return layouts.defaultDefinition(org(), me.userId(), object);
    }

    @PutMapping("/layouts")
    public LayoutInfo saveLayout(@PathVariable String object, @RequestBody LayoutRequest r,
                                 @AuthenticationPrincipal GenusUserDetails me) {
        return layouts.save(org(), me.userId(), object, r.name(), r.label(), r.definition());
    }

    @GetMapping("/layout-assignments")
    public List<AssignmentInfo> assignments(@PathVariable String object, @AuthenticationPrincipal GenusUserDetails me) {
        return layouts.assignments(org(), me.userId(), object);
    }

    @PostMapping("/layout-assignments")
    public void assign(@PathVariable String object, @RequestBody AssignmentRequest r,
                       @AuthenticationPrincipal GenusUserDetails me) {
        layouts.assign(org(), me.userId(), object, r.layout(), r.recordType(), r.role());
    }

    @DeleteMapping("/layout-assignments/{id}")
    public void unassign(@PathVariable String object, @PathVariable int id,
                         @AuthenticationPrincipal GenusUserDetails me) {
        layouts.unassign(org(), me.userId(), id);
    }
}
