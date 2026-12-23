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
import ru.mcs.genus.pivot.model.FieldType;
import ru.mcs.genus.pivot.model.PivotException;
import ru.mcs.genus.schema.ApiNames;
import ru.mcs.genus.schema.SchemaDto.FieldRequest;
import ru.mcs.genus.schema.SchemaService;
import ru.mcs.genus.security.GenusUserDetails;

import java.util.Arrays;
import java.util.List;

/** Мастера создания объектов и полей (шаг за шагом). Доступ только администратору (см. SecurityConfig). */
@Controller
@RequestMapping("/setup")
public class SetupController {

    public record TypeOption(FieldType type, String label, String description) {
    }

    private static final List<TypeOption> TYPES = List.of(
            new TypeOption(FieldType.TEXT, "Текст", "Короткая строка"),
            new TypeOption(FieldType.LONGTEXT, "Длинный текст", "Описание, заметки (не индексируется)"),
            new TypeOption(FieldType.NUMBER, "Число", "Целое или дробное"),
            new TypeOption(FieldType.DATE, "Дата", "Точная дата"),
            new TypeOption(FieldType.DATETIME, "Дата и время", "С часовым поясом"),
            new TypeOption(FieldType.BOOLEAN, "Флажок", "Да или нет"),
            new TypeOption(FieldType.PICKLIST, "Список", "Одно значение из списка"),
            new TypeOption(FieldType.MULTIPICKLIST, "Список с множественным выбором", "Несколько значений из списка"),
            new TypeOption(FieldType.LOOKUP, "Ссылка на запись", "Связь с записью другого объекта"),
            new TypeOption(FieldType.EMAIL, "Email", "Адрес электронной почты"),
            new TypeOption(FieldType.URL, "Ссылка (URL)", "Веб-адрес"),
            new TypeOption(FieldType.PHONE, "Телефон", "Номер телефона"),
            new TypeOption(FieldType.GEOPOINT, "Геоточка", "Широта и долгота"),
            new TypeOption(FieldType.ADDRESS, "Адрес", "Улица, город, регион, страна и координаты"));

    private static final String OBJ_KEY = "objectWizard";

    private final SchemaService schema;
    private final GenusProperties props;

    public SetupController(SchemaService schema, GenusProperties props) {
        this.schema = schema;
        this.props = props;
    }

    private int org() {
        return props.defaultOrgId();
    }

    private static String fieldKey(String objName) {
        return "fieldWizard:" + objName;
    }

    @GetMapping
    public String home() {
        return "redirect:/setup/objects";
    }

    @GetMapping("/objects")
    public String objects(Model model, @AuthenticationPrincipal GenusUserDetails me) {
        model.addAttribute("objects", schema.listObjects(org(), me.userId()));
        model.addAttribute("sets", schema.listGlobalValueSets(org(), me.userId()));
        return "setup/objects";
    }

    @GetMapping("/objects/{name}")
    public String object(@PathVariable String name, Model model, @AuthenticationPrincipal GenusUserDetails me) {
        model.addAttribute("detail", schema.getObject(org(), me.userId(), name));
        return "setup/object";
    }

    // ---- мастер объекта ----

    @GetMapping("/objects/new")
    public String objectStep1(Model model, HttpSession session) {
        model.addAttribute("state", objectState(session));
        return "setup/object-step1";
    }

    @PostMapping("/objects/new")
    public String objectStep1Post(@RequestParam String label,
                                  @RequestParam(required = false) String pluralLabel,
                                  @RequestParam(required = false) String objName,
                                  @RequestParam(required = false) String description,
                                  HttpSession session, Model model) {
        ObjectWizardState s = objectState(session);
        s.label = label.strip();
        s.pluralLabel = pluralLabel;
        s.description = description;
        s.objName = objName == null || objName.isBlank() ? ApiNames.fromLabel(label) : objName.strip();
        if (s.label.isEmpty() || s.objName.isEmpty()) {
            model.addAttribute("state", s);
            model.addAttribute("error", "Укажите название; API-имя не удалось построить из названия, введите его вручную.");
            return "setup/object-step1";
        }
        return "redirect:/setup/objects/new/review";
    }

    @GetMapping("/objects/new/review")
    public String objectReview(Model model, HttpSession session) {
        model.addAttribute("state", objectState(session));
        return "setup/object-review";
    }

    @PostMapping("/objects/new/create")
    public String objectCreate(HttpSession session, Model model, @AuthenticationPrincipal GenusUserDetails me) {
        ObjectWizardState s = objectState(session);
        try {
            schema.createObject(org(), me.userId(), s.objName, s.label, s.pluralLabel, s.description);
        } catch (PivotException e) {
            model.addAttribute("state", s);
            model.addAttribute("error", e.getMessage());
            return "setup/object-review";
        }
        session.removeAttribute(OBJ_KEY);
        return "redirect:/setup/objects/" + s.objName + "/fields/new";
    }

    // ---- мастер поля ----

    @GetMapping("/objects/{name}/fields/new")
    public String fieldStep1(@PathVariable String name, Model model, HttpSession session) {
        model.addAttribute("objName", name);
        model.addAttribute("types", TYPES);
        model.addAttribute("state", fieldState(session, name));
        return "setup/field-step1";
    }

    @PostMapping("/objects/{name}/fields/new")
    public String fieldStep1Post(@PathVariable String name, @RequestParam FieldType type, HttpSession session) {
        fieldState(session, name).type = type;
        return "redirect:/setup/objects/" + name + "/fields/new/details";
    }

    @GetMapping("/objects/{name}/fields/new/details")
    public String fieldStep2(@PathVariable String name, Model model, HttpSession session,
                             @AuthenticationPrincipal GenusUserDetails me) {
        FieldWizardState s = fieldState(session, name);
        if (s.type == null) {
            return "redirect:/setup/objects/" + name + "/fields/new";
        }
        fillStep2Model(model, name, s, me);
        return "setup/field-step2";
    }

    @PostMapping("/objects/{name}/fields/new/details")
    public String fieldStep2Post(@PathVariable String name,
                                 @RequestParam String label,
                                 @RequestParam(required = false) String fieldName,
                                 @RequestParam(required = false) String helpText,
                                 @RequestParam(defaultValue = "false") boolean required,
                                 @RequestParam(defaultValue = "false") boolean indexed,
                                 @RequestParam(defaultValue = "false") boolean unique,
                                 @RequestParam(required = false) Integer length,
                                 @RequestParam(required = false) String referenceObject,
                                 @RequestParam(required = false) String globalValueSet,
                                 @RequestParam(required = false) String valuesText,
                                 HttpSession session, Model model, @AuthenticationPrincipal GenusUserDetails me) {
        FieldWizardState s = fieldState(session, name);
        s.label = label.strip();
        s.fieldName = fieldName == null || fieldName.isBlank() ? ApiNames.fromLabel(label) : fieldName.strip();
        s.helpText = helpText;
        s.required = required;
        s.indexed = indexed || unique;
        s.unique = unique;
        s.length = length;
        s.referenceObject = referenceObject;
        s.globalValueSet = globalValueSet;
        s.valuesText = valuesText;
        if (s.label.isEmpty() || s.fieldName.isEmpty()) {
            fillStep2Model(model, name, s, me);
            model.addAttribute("error", "Укажите название; API-имя не удалось построить, введите его вручную.");
            return "setup/field-step2";
        }
        return "redirect:/setup/objects/" + name + "/fields/new/review";
    }

    @GetMapping("/objects/{name}/fields/new/review")
    public String fieldReview(@PathVariable String name, Model model, HttpSession session) {
        model.addAttribute("objName", name);
        model.addAttribute("state", fieldState(session, name));
        return "setup/field-review";
    }

    @PostMapping("/objects/{name}/fields/new/create")
    public String fieldCreate(@PathVariable String name, HttpSession session, Model model,
                              @AuthenticationPrincipal GenusUserDetails me) {
        FieldWizardState s = fieldState(session, name);
        try {
            schema.addField(org(), me.userId(), name, new FieldRequest(s.fieldName, s.label, s.type, s.required,
                    s.indexed, s.unique, s.length, blankToNull(s.referenceObject), blankToNull(s.globalValueSet),
                    lines(s.valuesText), s.helpText));
        } catch (PivotException e) {
            model.addAttribute("objName", name);
            model.addAttribute("state", s);
            model.addAttribute("error", e.getMessage());
            return "setup/field-review";
        }
        session.removeAttribute(fieldKey(name));
        return "redirect:/setup/objects/" + name;
    }

    private void fillStep2Model(Model model, String name, FieldWizardState s, GenusUserDetails me) {
        model.addAttribute("objName", name);
        model.addAttribute("state", s);
        model.addAttribute("objects", schema.listObjects(org(), me.userId()));
        model.addAttribute("sets", schema.listGlobalValueSets(org(), me.userId()));
    }

    private static ObjectWizardState objectState(HttpSession session) {
        ObjectWizardState s = (ObjectWizardState) session.getAttribute(OBJ_KEY);
        if (s == null) {
            s = new ObjectWizardState();
            session.setAttribute(OBJ_KEY, s);
        }
        return s;
    }

    private static FieldWizardState fieldState(HttpSession session, String objName) {
        FieldWizardState s = (FieldWizardState) session.getAttribute(fieldKey(objName));
        if (s == null) {
            s = new FieldWizardState();
            session.setAttribute(fieldKey(objName), s);
        }
        return s;
    }

    private static List<String> lines(String text) {
        return text == null ? List.of() : Arrays.asList(text.split("\\R"));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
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
