package ru.mcs.genus.web;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import ru.mcs.genus.config.GenusProperties;
import ru.mcs.genus.pivot.model.PivotException;
import ru.mcs.genus.search.PersonSearchService;
import ru.mcs.genus.search.PersonSearchService.SearchResult;
import ru.mcs.genus.security.GenusUserDetails;

@Controller
public class SearchController {

    private final PersonSearchService search;
    private final GenusProperties props;

    public SearchController(PersonSearchService search, GenusProperties props) {
        this.search = search;
        this.props = props;
    }

    @GetMapping("/search")
    public String page(@RequestParam(defaultValue = "") String q, @RequestParam(required = false) Integer from,
                       @RequestParam(required = false) Integer to, Model model,
                       @AuthenticationPrincipal GenusUserDetails me) {
        model.addAttribute("q", q);
        model.addAttribute("from", from);
        model.addAttribute("to", to);
        boolean asked = !q.isBlank() || from != null || to != null;
        model.addAttribute("asked", asked);
        try {
            model.addAttribute("result", search.search(props.defaultOrgId(), me.userId(), q, from, to));
        } catch (PivotException e) {
            model.addAttribute("error", e.getMessage());
        }
        return "search";
    }

    @GetMapping("/api/search/persons")
    @ResponseBody
    public SearchResult api(@RequestParam(defaultValue = "") String q, @RequestParam(required = false) Integer from,
                            @RequestParam(required = false) Integer to, @AuthenticationPrincipal GenusUserDetails me) {
        return search.search(props.defaultOrgId(), me.userId(), q, from, to);
    }
}
