package ru.mcs.genus.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import ru.mcs.genus.access.AccessException;
import ru.mcs.genus.config.GenusProperties;
import ru.mcs.genus.layout.RecordFormService;
import ru.mcs.genus.layout.RecordFormService.RecordRef;
import ru.mcs.genus.pivot.model.PivotException;
import ru.mcs.genus.security.GenusUserDetails;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Формы создания, изменения и удаления записей. */
@Controller
@RequestMapping("/records")
public class RecordFormController {

    private final RecordFormService forms;
    private final GenusProperties props;

    public RecordFormController(RecordFormService forms, GenusProperties props) {
        this.forms = forms;
        this.props = props;
    }

    private int org() {
        return props.defaultOrgId();
    }

    private String locale() {
        return props.locale().defaultLocale();
    }

    @GetMapping("/new/{object}")
    public String createForm(@PathVariable String object, @RequestParam(required = false) String rt,
                             @RequestParam Map<String, String> params, Model model,
                             @AuthenticationPrincipal GenusUserDetails me) {
        Map<String, String> prefill = new HashMap<>(params);
        prefill.remove("rt");
        Integer rtId = forms.resolveRt(org(), object, rt);
        fill(model, forms.form(org(), me.userId(), object, rtId, null, prefill, locale()),
                "/records/new/" + object, rt, null);
        return "records/form";
    }

    @PostMapping("/new/{object}")
    public String create(@PathVariable String object, @RequestParam(required = false) String rt,
                         HttpServletRequest request, Model model, @AuthenticationPrincipal GenusUserDetails me) {
        Integer rtId = forms.resolveRt(org(), object, rt);
        Map<String, String> values = new HashMap<>();
        try {
            values = forms.collect(org(), me.userId(), object, rtId, request.getParameterMap());
            UUID guid = forms.create(org(), me.userId(), object, rtId, values);
            return "redirect:/records/" + guid;
        } catch (AccessException | PivotException e) {
            fill(model, forms.form(org(), me.userId(), object, rtId, null, values, locale()),
                    "/records/new/" + object, rt, e.getMessage());
            return "records/form";
        }
    }

    @GetMapping("/{guid}/edit")
    public String editForm(@PathVariable UUID guid, Model model, @AuthenticationPrincipal GenusUserDetails me) {
        RecordRef ref = forms.recordRef(org(), me.userId(), guid);
        fill(model, forms.form(org(), me.userId(), ref.objectName(), ref.rtId(), guid, null, locale()),
                "/records/" + guid + "/edit", null, null);
        return "records/form";
    }

    @PostMapping("/{guid}/edit")
    public String edit(@PathVariable UUID guid, HttpServletRequest request, Model model,
                       @AuthenticationPrincipal GenusUserDetails me) {
        RecordRef ref = forms.recordRef(org(), me.userId(), guid);
        Map<String, String> values = new HashMap<>();
        try {
            values = forms.collect(org(), me.userId(), ref.objectName(), ref.rtId(), request.getParameterMap());
            forms.update(org(), me.userId(), guid, ref.objectName(), values);
            return "redirect:/records/" + guid;
        } catch (AccessException | PivotException e) {
            fill(model, forms.form(org(), me.userId(), ref.objectName(), ref.rtId(), guid, values, locale()),
                    "/records/" + guid + "/edit", null, e.getMessage());
            return "records/form";
        }
    }

    @GetMapping("/{guid}/delete")
    public String deleteConfirm(@PathVariable UUID guid, Model model, @AuthenticationPrincipal GenusUserDetails me) {
        RecordRef ref = forms.recordRef(org(), me.userId(), guid);
        model.addAttribute("guid", guid);
        model.addAttribute("objectName", ref.objectName());
        model.addAttribute("error", null);
        return "records/delete";
    }

    @PostMapping("/{guid}/delete")
    public String delete(@PathVariable UUID guid, Model model, @AuthenticationPrincipal GenusUserDetails me) {
        RecordRef ref = forms.recordRef(org(), me.userId(), guid);
        try {
            forms.delete(org(), me.userId(), guid);
            return "redirect:/persons";
        } catch (AccessException | PivotException e) {
            model.addAttribute("guid", guid);
            model.addAttribute("objectName", ref.objectName());
            model.addAttribute("error", e.getMessage());
            return "records/delete";
        }
    }

    private void fill(Model model, RecordFormService.FormModel form, String action, String rt, String error) {
        model.addAttribute("form", form);
        model.addAttribute("action", action);
        model.addAttribute("rt", rt == null ? "" : rt);
        model.addAttribute("error", error);
    }

    @org.springframework.web.bind.annotation.ExceptionHandler(AccessException.class)
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.FORBIDDEN)
    @org.springframework.web.bind.annotation.ResponseBody
    public String denied(AccessException e) {
        return e.getMessage();
    }

    @org.springframework.web.bind.annotation.ExceptionHandler(PivotException.class)
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.BAD_REQUEST)
    @org.springframework.web.bind.annotation.ResponseBody
    public String bad(PivotException e) {
        return e.getMessage();
    }
}
