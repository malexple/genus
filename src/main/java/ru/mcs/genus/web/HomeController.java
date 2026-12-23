package ru.mcs.genus.web;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import ru.mcs.genus.security.GenusUserDetails;

@Controller
public class HomeController {

    @GetMapping("/")
    public String index(Model model, @AuthenticationPrincipal GenusUserDetails user) {
        model.addAttribute("email", user.email());
        model.addAttribute("totpEnabled", user.totpEnabled());
        return "index";
    }

    @GetMapping("/login")
    public String login() {
        return "login";
    }
}
