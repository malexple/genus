package ru.mcs.genus.web;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import ru.mcs.genus.access.AccessException;
import ru.mcs.genus.config.GenusProperties;
import ru.mcs.genus.security.GenusUserDetails;
import ru.mcs.genus.security.InvitationService;

@Controller
public class InviteController {

    private final InvitationService invitations;
    private final GenusProperties props;

    public InviteController(InvitationService invitations, GenusProperties props) {
        this.invitations = invitations;
        this.props = props;
    }

    @GetMapping("/invite/{token}")
    public String show(@PathVariable String token, Model model, @AuthenticationPrincipal GenusUserDetails user) {
        return render(token, model, user, null);
    }

    @PostMapping("/invite/{token}/register")
    public String register(@PathVariable String token, @RequestParam String email,
                           @RequestParam(required = false) String displayName,
                           @RequestParam String password, Model model) {
        try {
            invitations.register(props.defaultOrgId(), token, email, displayName, password);
            return "redirect:/login?registered";
        } catch (AccessException e) {
            return render(token, model, null, e.getMessage());
        }
    }

    @PostMapping("/invite/{token}/join")
    public String join(@PathVariable String token, Model model, @AuthenticationPrincipal GenusUserDetails user) {
        if (user == null) {
            return "redirect:/login";
        }
        try {
            invitations.join(props.defaultOrgId(), token, user.userId());
            return "redirect:/";
        } catch (AccessException e) {
            return render(token, model, user, e.getMessage());
        }
    }

    private String render(String token, Model model, GenusUserDetails user, String error) {
        model.addAttribute("token", token);
        model.addAttribute("info", invitations.peek(token).orElse(null));
        model.addAttribute("loggedIn", user != null);
        model.addAttribute("error", error);
        return "invite";
    }
}
