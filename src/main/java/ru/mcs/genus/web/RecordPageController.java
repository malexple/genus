package ru.mcs.genus.web;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;
import ru.mcs.genus.access.AccessLevel;
import ru.mcs.genus.access.PersonDirectoryRepository;
import ru.mcs.genus.access.VisibilityService;
import ru.mcs.genus.config.GenusProperties;
import ru.mcs.genus.layout.RecordFormService;
import ru.mcs.genus.layout.RecordPageService;
import ru.mcs.genus.pivot.repo.MetadataRepository;
import ru.mcs.genus.security.GenusUserDetails;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Controller
public class RecordPageController {

    public record PersonRow(UUID guid, String name, String level) {
    }

    private final RecordPageService pages;
    private final RecordFormService forms;
    private final VisibilityService visibility;
    private final PersonDirectoryRepository directory;
    private final MetadataRepository meta;
    private final GenusProperties props;

    public RecordPageController(RecordPageService pages, RecordFormService forms, VisibilityService visibility,
                                PersonDirectoryRepository directory, MetadataRepository meta, GenusProperties props) {
        this.pages = pages;
        this.forms = forms;
        this.visibility = visibility;
        this.directory = directory;
        this.meta = meta;
        this.props = props;
    }

    @GetMapping("/records/{guid}")
    public String record(@PathVariable UUID guid, Model model, @AuthenticationPrincipal GenusUserDetails me) {
        var page = pages.build(props.defaultOrgId(), me.userId(), guid, props.locale().defaultLocale())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        model.addAttribute("page", page);
        model.addAttribute("canEdit", forms.canEdit(me.userId()) && !page.limited());
        return "records/view";
    }

    @GetMapping("/persons")
    public String persons(Model model, @AuthenticationPrincipal GenusUserDetails me) {
        int orgId = props.defaultOrgId();
        int personObj = meta.findObject(orgId, "Person").orElseThrow().objId();
        Map<UUID, AccessLevel> levels = visibility.visibility(orgId, me.userId());
        Map<UUID, String> names = directory.names(orgId, personObj, new ArrayList<>(levels.keySet()));
        List<PersonRow> rows = new ArrayList<>();
        names.forEach((guid, name) -> rows.add(new PersonRow(guid, name == null ? "" : name,
                levels.get(guid) == AccessLevel.FULL ? "" : "ограниченный доступ")));
        rows.sort(Comparator.comparing(PersonRow::name, String.CASE_INSENSITIVE_ORDER));
        model.addAttribute("rows", rows);
        model.addAttribute("canEdit", forms.canEdit(me.userId()));
        return "records/persons";
    }
}
