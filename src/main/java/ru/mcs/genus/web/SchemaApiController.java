package ru.mcs.genus.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import ru.mcs.genus.config.GenusProperties;
import ru.mcs.genus.schema.SchemaDto.FieldInfo;
import ru.mcs.genus.schema.SchemaDto.FieldRequest;
import ru.mcs.genus.schema.SchemaDto.FieldUpdate;
import ru.mcs.genus.schema.SchemaDto.GlobalSetInfo;
import ru.mcs.genus.schema.SchemaDto.ObjectDetail;
import ru.mcs.genus.schema.SchemaDto.ObjectSummary;
import ru.mcs.genus.schema.SchemaDto.ValueDef;
import ru.mcs.genus.schema.SchemaService;
import ru.mcs.genus.security.GenusUserDetails;

import java.util.List;

@RestController
@RequestMapping("/api/schema")
public class SchemaApiController {

    public record ObjectRequest(String name, String label, String pluralLabel, String description) {
    }

    public record TranslationRequest(String label, String pluralLabel) {
    }

    public record GlobalSetRequest(String name, String label, List<ValueDef> values) {
    }

    private final SchemaService schema;
    private final GenusProperties props;

    public SchemaApiController(SchemaService schema, GenusProperties props) {
        this.schema = schema;
        this.props = props;
    }

    private int org() {
        return props.defaultOrgId();
    }

    @GetMapping("/objects")
    public List<ObjectSummary> objects(@AuthenticationPrincipal GenusUserDetails me) {
        return schema.listObjects(org(), me.userId());
    }

    @GetMapping("/objects/{name}")
    public ObjectDetail object(@PathVariable String name, @AuthenticationPrincipal GenusUserDetails me) {
        return schema.getObject(org(), me.userId(), name);
    }

    @PostMapping("/objects")
    public ObjectSummary createObject(@RequestBody ObjectRequest r, @AuthenticationPrincipal GenusUserDetails me) {
        return schema.createObject(org(), me.userId(), r.name(), r.label(), r.pluralLabel(), r.description());
    }

    @PutMapping("/objects/{name}")
    public ObjectSummary updateObject(@PathVariable String name, @RequestBody ObjectRequest r,
                                      @AuthenticationPrincipal GenusUserDetails me) {
        return schema.updateObject(org(), me.userId(), name, r.label(), r.pluralLabel(), r.description());
    }

    @PostMapping("/objects/{name}/fields")
    public FieldInfo addField(@PathVariable String name, @RequestBody FieldRequest r,
                              @AuthenticationPrincipal GenusUserDetails me) {
        return schema.addField(org(), me.userId(), name, r);
    }

    @PutMapping("/objects/{name}/fields/{field}")
    public FieldInfo updateField(@PathVariable String name, @PathVariable String field, @RequestBody FieldUpdate u,
                                 @AuthenticationPrincipal GenusUserDetails me) {
        return schema.updateField(org(), me.userId(), name, field, u);
    }

    @PostMapping("/objects/{name}/fields/{field}/values")
    public void addFieldValue(@PathVariable String name, @PathVariable String field, @RequestBody ValueDef v,
                              @AuthenticationPrincipal GenusUserDetails me) {
        schema.addFieldValue(org(), me.userId(), name, field, v);
    }

    @PutMapping("/objects/{name}/translations/{locale}")
    public void translateObject(@PathVariable String name, @PathVariable String locale,
                                @RequestBody TranslationRequest r, @AuthenticationPrincipal GenusUserDetails me) {
        schema.translateObject(org(), me.userId(), name, locale, r.label(), r.pluralLabel());
    }

    @PutMapping("/objects/{name}/fields/{field}/translations/{locale}")
    public void translateField(@PathVariable String name, @PathVariable String field, @PathVariable String locale,
                               @RequestBody TranslationRequest r, @AuthenticationPrincipal GenusUserDetails me) {
        schema.translateField(org(), me.userId(), name, field, locale, r.label());
    }

    @GetMapping("/global-value-sets")
    public List<GlobalSetInfo> sets(@AuthenticationPrincipal GenusUserDetails me) {
        return schema.listGlobalValueSets(org(), me.userId());
    }

    @PostMapping("/global-value-sets")
    public GlobalSetInfo createSet(@RequestBody GlobalSetRequest r, @AuthenticationPrincipal GenusUserDetails me) {
        return schema.createGlobalValueSet(org(), me.userId(), r.name(), r.label(), r.values());
    }

    @PostMapping("/global-value-sets/{name}/values")
    public void addGlobalValue(@PathVariable String name, @RequestBody ValueDef v,
                               @AuthenticationPrincipal GenusUserDetails me) {
        schema.addGlobalValue(org(), me.userId(), name, v);
    }
}
