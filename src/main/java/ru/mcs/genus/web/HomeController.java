package ru.mcs.genus.web;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import ru.mcs.genus.schema.AdminRepository;
import ru.mcs.genus.security.GenusUserDetails;

@Controller
public class HomeController {

    private final AdminRepository admins;

    public HomeController(AdminRepository admins) {
        this.admins = admins;
    }

    @GetMapping("/")
    public String index(Model model, @AuthenticationPrincipal GenusUserDetails user) {
        model.addAttribute("email", user.email());
        model.addAttribute("totpEnabled", user.totpEnabled());
        model.addAttribute("admin", admins.isAdmin(user.userId()));
        return "index";
    }

    @GetMapping("/login")
    public String login() {
        return "login";
    }
}
