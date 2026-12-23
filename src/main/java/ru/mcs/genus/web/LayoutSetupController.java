package ru.mcs.genus.web;

import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import ru.mcs.genus.access.AccessException;
import ru.mcs.genus.config.GenusProperties;
import ru.mcs.genus.layout.LayoutDsl;
import ru.mcs.genus.layout.LayoutDto.Definition;
import ru.mcs.genus.layout.LayoutDto.LayoutInfo;
import ru.mcs.genus.layout.LayoutService;
import ru.mcs.genus.pivot.model.PivotException;
import ru.mcs.genus.schema.RecordTypeService;
import ru.mcs.genus.schema.SchemaService;
import ru.mcs.genus.security.GenusUserDetails;

import java.util.List;
import java.util.UUID;

/** Пошаговый редактор раскладок и назначения раскладок. Только администратор (см. SecurityConfig). */
@Controller
@RequestMapping("/setup/objects/{object}/layouts")
public class LayoutSetupController {

    private final LayoutService layouts;
    private final SchemaService schema;
    private final RecordTypeService recordTypes;
    private final GenusProperties props;

    public LayoutSetupController(LayoutService layouts, SchemaService schema, RecordTypeService recordTypes,
                                 GenusProperties props) {
        this.layouts = layouts;
        this.schema = schema;
        this.recordTypes = recordTypes;
        this.props = props;
    }

    private int org() {
        return props.defaultOrgId();
    }

    private static String key(String object) {
        return "layoutWizard:" + object;
    }

    private static LayoutWizardState state(HttpSession session, String object) {
        LayoutWizardState s = (LayoutWizardState) session.getAttribute(key(object));
        if (s == null) {
            s = new LayoutWizardState();
            session.setAttribute(key(object), s);
        }
        return s;
    }

    @GetMapping
    public String list(@PathVariable String object, Model model, @AuthenticationPrincipal GenusUserDetails me) {
        model.addAttribute("object", object);
        model.addAttribute("layouts", layouts.list(org(), me.userId(), object));
        model.addAttribute("assignments", layouts.assignments(org(), me.userId(), object));
        model.addAttribute("recordTypes", recordTypes.list(org(), me.userId(), object));
        return "setup/layouts";
    }

    @PostMapping("/assign")
    public String assign(@PathVariable String object, @RequestParam String layout,
                         @RequestParam(required = false) String recordType,
                         @RequestParam(required = false) String role,
                         @AuthenticationPrincipal GenusUserDetails me) {
        layouts.assign(org(), me.userId(), object, layout, recordType, role);
        return "redirect:/setup/objects/" + object + "/layouts";
    }

    @PostMapping("/assignments/{id}/delete")
    public String unassign(@PathVariable String object, @PathVariable int id,
                           @AuthenticationPrincipal GenusUserDetails me) {
        layouts.unassign(org(), me.userId(), id);
        return "redirect:/setup/objects/" + object + "/layouts";
    }

    @GetMapping("/new")
    public String startNew(@PathVariable String object, HttpSession session) {
        session.setAttribute(key(object), new LayoutWizardState());
        return "redirect:/setup/objects/" + object + "/layouts/wizard/1";
    }

    @GetMapping("/{layout}/edit")
    public String startEdit(@PathVariable String object, @PathVariable String layout, HttpSession session,
                            @AuthenticationPrincipal GenusUserDetails me) {
        LayoutInfo info = layouts.list(org(), me.userId(), object).stream()
                .filter(l -> l.name().equals(layout)).findFirst()
                .orElseThrow(() -> new PivotException("Unknown layout: " + layout));
        LayoutWizardState s = new LayoutWizardState();
        s.existing = true;
        s.name = info.name();
        s.label = info.label();
        s.sectionsText = LayoutDsl.sectionsToText(info.definition().sections());
        s.relatedText = LayoutDsl.relatedToText(info.definition().relatedLists());
        session.setAttribute(key(object), s);
        return "redirect:/setup/objects/" + object + "/layouts/wizard/1";
    }

    @GetMapping("/wizard/1")
    public String step1(@PathVariable String object, Model model, HttpSession session) {
        model.addAttribute("object", object);
        model.addAttribute("state", state(session, object));
        return "setup/layout-step1";
    }

    @PostMapping("/wizard/1")
    public String step1Post(@PathVariable String object, @RequestParam String name,
                            @RequestParam(required = false) String label, HttpSession session, Model model) {
        LayoutWizardState s = state(session, object);
        if (!s.existing) {
            s.name = name.strip();
        }
        s.label = label;
        if (s.name == null || s.name.isEmpty()) {
            model.addAttribute("object", object);
            model.addAttribute("state", s);
            model.addAttribute("error", "Укажите имя раскладки (латиницей).");
            return "setup/layout-step1";
        }
        return "redirect:/setup/objects/" + object + "/layouts/wizard/2";
    }

    @GetMapping("/wizard/2")
    public String step2(@PathVariable String object, @RequestParam(defaultValue = "false") boolean useDefault,
                        Model model, HttpSession session, @AuthenticationPrincipal GenusUserDetails me) {
        LayoutWizardState s = state(session, object);
        if (useDefault) {
            Definition d = layouts.defaultDefinition(org(), me.userId(), object);
            s.sectionsText = LayoutDsl.sectionsToText(d.sections());
        }
        model.addAttribute("object", object);
        model.addAttribute("state", s);
        model.addAttribute("fields", schema.getObject(org(), me.userId(), object).fields());
        return "setup/layout-step2";
    }

    @PostMapping("/wizard/2")
    public String step2Post(@PathVariable String object, @RequestParam String sectionsText, HttpSession session) {
        state(session, object).sectionsText = sectionsText;
        return "redirect:/setup/objects/" + object + "/layouts/wizard/3";
    }

    @GetMapping("/wizard/3")
    public String step3(@PathVariable String object, @RequestParam(defaultValue = "false") boolean useDefault,
                        Model model, HttpSession session, @AuthenticationPrincipal GenusUserDetails me) {
        LayoutWizardState s = state(session, object);
        Definition d = layouts.defaultDefinition(org(), me.userId(), object);
        if (useDefault) {
            s.relatedText = LayoutDsl.relatedToText(d.relatedLists());
        }
        model.addAttribute("object", object);
        model.addAttribute("state", s);
        model.addAttribute("suggestions", LayoutDsl.relatedToText(d.relatedLists()));
        return "setup/layout-step3";
    }

    @PostMapping("/wizard/3")
    public String step3Post(@PathVariable String object, @RequestParam(required = false) String relatedText,
                            HttpSession session) {
        state(session, object).relatedText = relatedText == null ? "" : relatedText;
        return "redirect:/setup/objects/" + object + "/layouts/wizard/review";
    }

    @GetMapping("/wizard/review")
    public String review(@PathVariable String object, Model model, HttpSession session) {
        LayoutWizardState s = state(session, object);
        model.addAttribute("object", object);
        model.addAttribute("state", s);
        try {
            model.addAttribute("definition", definition(s));
        } catch (PivotException e) {
            model.addAttribute("error", e.getMessage());
        }
        return "setup/layout-review";
    }

    @PostMapping("/wizard/save")
    public String save(@PathVariable String object, HttpSession session, Model model,
                       @AuthenticationPrincipal GenusUserDetails me) {
        LayoutWizardState s = state(session, object);
        try {
            layouts.save(org(), me.userId(), object, s.name, s.label, definition(s));
        } catch (PivotException e) {
            model.addAttribute("object", object);
            model.addAttribute("state", s);
            model.addAttribute("error", e.getMessage());
            return "setup/layout-review";
        }
        session.removeAttribute(key(object));
        return "redirect:/setup/objects/" + object + "/layouts";
    }

    private static Definition definition(LayoutWizardState s) {
        return new Definition(LayoutDsl.parseSections(s.sectionsText), LayoutDsl.parseRelated(s.relatedText));
    }

    @ExceptionHandler(AccessException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    @ResponseBody
    public String denied(AccessException e) {
        return e.getMessage();
    }

    @ExceptionHandler(PivotException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ResponseBody
    public String bad(PivotException e) {
        return e.getMessage();
    }
}
