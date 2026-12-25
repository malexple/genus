package ru.mcs.genus.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;
import ru.mcs.genus.access.AccessLevel;
import ru.mcs.genus.layout.RecordFormService;
import ru.mcs.genus.layout.RecordPageService;
import ru.mcs.genus.search.PersonSearchService;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class UiTemplateRenderTest {

    private static final UUID GUID = UUID.fromString("3a1aa8de-96b4-4f0c-a94a-13a798a33f28");
    private SpringTemplateEngine engine;

    @BeforeEach
    void setUp() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        resolver.setCacheable(false);
        engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
    }

    @Test
    void rendersApplicationShellAndHome() {
        String html = render("index", Map.of("email", "researcher@example.org", "admin", true));

        assertThat(html).contains("История рода", "Настройка схемы", "/css/genus.css", "researcher@example.org");
        assertThat(count(html, "<html")).isEqualTo(1);
    }

    @Test
    void rendersLoginWithoutShell() {
        String html = render("login", Map.of("param", Map.of("error", new String[]{"true"})));

        assertThat(html).contains("Вход в архив", "Неверный email", "/css/genus.css");
        assertThat(html).doesNotContain("app-sidebar");
    }

    @Test
    void rendersPersonDirectory() {
        var rows = List.of(new RecordPageController.PersonRow(GUID, "Анна Смирнова", ""),
                new RecordPageController.PersonRow(UUID.randomUUID(), "Пётр Смирнов", "ограниченный доступ"));

        String html = render("records/persons", Map.of("rows", rows, "canEdit", true));

        assertThat(html).contains("Анна Смирнова", "Добавить персону", "Ограниченный");
    }

    @Test
    void rendersDynamicRecordPage() {
        var section = new RecordPageService.SectionView("Основное", 2, List.of(
                new RecordPageService.Item("Имя", new RecordPageService.Cell("Анна Смирнова", null)),
                new RecordPageService.Item("Пол", new RecordPageService.Cell("Женский", null))));
        var related = new RecordPageService.RelatedView("Факты", "Fact", "Person",
                List.of("Тип", "Дата"), List.of(List.of(new RecordPageService.Cell("Рождение", null),
                        new RecordPageService.Cell("01.01.1900", null))));
        var page = new RecordPageService.RecordPage(GUID, "Person", "Персона", "Анна Смирнова",
                null, false, List.of(section), List.of(related));

        String html = render("records/view", Map.of("page", page, "canEdit", true));

        assertThat(html).contains("Анна Смирнова", "Основное", "Факты", "Рождение", "Изменить");
    }

    @Test
    void rendersDynamicForm() {
        var field = new RecordFormService.FormField("PrimaryName", "Основное имя", "text", true,
                "Имя, используемое в архиве", "Анна Смирнова", List.of(), Map.of());
        var form = new RecordFormService.FormModel("Person", "Персона", null, GUID,
                List.of(new RecordFormService.FormSection("Основное", 2, List.of(field))));

        String html = render("records/form", vars("form", form, "action", "/records/" + GUID + "/edit",
                "rt", "", "error", null));

        assertThat(html).contains("Основное имя", "Анна Смирнова", "required", "Сохранить");
    }

    @Test
    void rendersSearchResults() {
        var result = new PersonSearchService.SearchResult(List.of(
                new PersonSearchService.Hit(GUID, "Анна Смирнова", AccessLevel.FULL, 1900)), false);

        String html = render("search", vars("q", "Анна", "from", 1800, "to", 1950,
                "asked", true, "result", result, "error", null));

        assertThat(html).contains("Анна Смирнова", "1900", "Найдено: 1");
    }

    @Test
    void rendersDeleteConfirmation() {
        String html = render("records/delete", vars("guid", GUID, "objectName", "Person", "error", null));

        assertThat(html).contains("Удалить запись?", "Необратимое действие");
    }

    private String render(String template, Map<String, Object> variables) {
        Map<String, Object> model = new HashMap<>(variables);
        model.putIfAbsent("currentEmail", "researcher@example.org");
        model.putIfAbsent("isAdmin", true);
        Object parameterObject = model.remove("param");
        var request = new MockHttpServletRequest();
        if (parameterObject instanceof Map<?, ?> parameters) {
            parameters.forEach((name, value) -> request.setParameter((String) name, ((String[]) value)[0]));
        }
        var application = JakartaServletWebApplication.buildApplication(new MockServletContext());
        var exchange = application.buildExchange(request, new MockHttpServletResponse());
        return engine.process(template, new WebContext(exchange, Locale.forLanguageTag("ru"), model));
    }

    private Map<String, Object> vars(Object... pairs) {
        Map<String, Object> values = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            values.put((String) pairs[i], pairs[i + 1]);
        }
        return values;
    }

    private int count(String value, String needle) {
        return value.split(java.util.regex.Pattern.quote(needle), -1).length - 1;
    }
}
