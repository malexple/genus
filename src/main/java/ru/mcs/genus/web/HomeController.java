package ru.mcs.genus.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import ru.mcs.genus.config.GenusProperties;

@Controller
public class HomeController {

    private final GenusProperties props;

    public HomeController(GenusProperties props) {
        this.props = props;
    }

    @GetMapping("/")
    public String index(Model model) {
        model.addAttribute("orgId", props.defaultOrgId());
        return "index";
    }
}
