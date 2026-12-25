package ru.mcs.genus.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import ru.mcs.genus.schema.AdminRepository;
import ru.mcs.genus.security.GenusUserDetails;

/** Общие данные каркаса интерфейса для всех страниц. */
@ControllerAdvice
public class WebModelAdvice {

    private final AdminRepository admins;

    public WebModelAdvice(AdminRepository admins) {
        this.admins = admins;
    }

    @ModelAttribute
    public void shellAttributes(Model model, @AuthenticationPrincipal GenusUserDetails user,
                                HttpServletRequest request) {
        if (request.getRequestURI().startsWith(request.getContextPath() + "/api/")) {
            return;
        }
        model.addAttribute("currentEmail", user == null ? "" : user.email());
        model.addAttribute("isAdmin", user != null && admins.isAdmin(user.userId()));
    }
}
