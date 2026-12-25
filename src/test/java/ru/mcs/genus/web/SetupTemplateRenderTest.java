package ru.mcs.genus.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;
import ru.mcs.genus.layout.LayoutDto;
import ru.mcs.genus.pivot.model.FieldType;
import ru.mcs.genus.pivot.repo.RecordTypeRepository;
import ru.mcs.genus.schema.SchemaDto;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class SetupTemplateRenderTest {

    private SpringTemplateEngine engine;

    @BeforeEach
    void setUp() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
    }

    static Stream<Arguments> pages() {
        var person = new SchemaDto.ObjectSummary(1, "Person", "Персона", "Персоны",
                "Человек в родословной", false, true, 7);
        var photo = new SchemaDto.ObjectSummary(2, "Photo", "Фотография", "Фотографии",
                "Семейная фотография", true, true, 2);
        var gender = new SchemaDto.GlobalSetInfo("Gender", "Пол", 4);
        var confidence = new SchemaDto.GlobalSetInfo("Confidence", "Достоверность", 3);
        var primaryName = new SchemaDto.FieldInfo(1, "PrimaryName", "Основное имя", "text", 0,
                true, false, true, false, null, null, 255, "Имя персоны", List.of());
        var genderField = new SchemaDto.FieldInfo(2, "Gender", "Пол", "picklist", 1,
                true, false, false, false, null, "Gender", null, null,
                List.of(new SchemaDto.PickValue(1, "Female", true, Map.of("ru", "Женский"))));
        var detail = new SchemaDto.ObjectDetail(person, List.of(primaryName, genderField));
        var definition = new LayoutDto.Definition(List.of(new LayoutDto.Section("Основное", 2,
                        List.of("PrimaryName", "Gender"))),
                List.of(new LayoutDto.RelatedList("Fact", "Person", "Факты", List.of("FactType", "Date"))));
        var layout = new LayoutDto.LayoutInfo("PersonDefault", "Персона · стандартная", definition);
        var assignment = new LayoutDto.AssignmentInfo(1, "PersonDefault", null, null);
        var recordType = new RecordTypeRepository.RecordTypeRow(1, 1, "Research", "Исследование", true, false);

        ObjectWizardState objectState = new ObjectWizardState();
        objectState.label = "Фотография";
        objectState.pluralLabel = "Фотографии";
        objectState.objName = "Photo";
        objectState.description = "Семейная фотография";

        FieldWizardState fieldState = new FieldWizardState();
        fieldState.type = FieldType.PICKLIST;
        fieldState.label = "Тип фотографии";
        fieldState.fieldName = "PhotoType";
        fieldState.globalValueSet = "PhotoKind";
        fieldState.valuesText = "Portrait\nGroup";
        fieldState.helpText = "Формат снимка";
        fieldState.required = true;
        fieldState.indexed = true;

        LayoutWizardState layoutState = new LayoutWizardState();
        layoutState.name = "PersonResearch";
        layoutState.label = "Персона · исследование";
        layoutState.existing = true;
        layoutState.sectionsText = "[Основное | 2]\nPrimaryName\nGender";
        layoutState.relatedText = "Fact.Person | Факты | FactType, Date";

        var objectSummary = List.of(person, photo);
        var globalSets = List.of(gender, confidence);
        var fieldTypes = List.of(new SetupController.TypeOption(FieldType.TEXT, "Текст", "Короткая строка"),
                new SetupController.TypeOption(FieldType.DATE, "Дата", "Точная дата"),
                new SetupController.TypeOption(FieldType.PICKLIST, "Список", "Одно значение из списка"));

        return Stream.of(
                Arguments.of("setup/objects", vars("objects", objectSummary, "sets", globalSets), "Глобальные списки"),
                Arguments.of("setup/object", vars("detail", detail), "Поля объекта"),
                Arguments.of("setup/object-step1", vars("state", objectState), "Названия и описание"),
                Arguments.of("setup/object-review", vars("state", objectState), "Создать и добавить поля"),
                Arguments.of("setup/field-step1", vars("objName", "Person", "types", fieldTypes, "state", fieldState), "Выберите тип поля"),
                Arguments.of("setup/field-step2", vars("objName", "Person", "state", fieldState,
                        "objects", objectSummary, "sets", globalSets), "Собственные значения"),
                Arguments.of("setup/field-review", vars("objName", "Person", "state", fieldState), "Создать поле"),
                Arguments.of("setup/layouts", vars("object", "Person", "layouts", List.of(layout),
                        "assignments", List.of(assignment), "recordTypes", List.of(recordType)), "Назначить раскладку"),
                Arguments.of("setup/layout-step1", vars("object", "Person", "state", layoutState), "Изменение раскладки"),
                Arguments.of("setup/layout-step2", vars("object", "Person", "state", layoutState,
                        "fields", detail.fields()), "Доступные поля"),
                Arguments.of("setup/layout-step3", vars("object", "Person", "state", layoutState,
                        "suggestions", "Fact.Person | Факты | FactType, Date"), "Что можно подключить"),
                Arguments.of("setup/layout-review", vars("object", "Person", "state", layoutState,
                        "definition", definition), "Сохранить раскладку")
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("pages")
    void rendersSetupPage(String template, Map<String, Object> model, String expected) {
        String html = render(template, model);

        assertThat(html).contains(expected, "/css/genus.css", "Настройка схемы");
        assertThat(html.split("<html", -1)).hasSize(2);
    }

    private String render(String template, Map<String, Object> variables) {
        Map<String, Object> model = new HashMap<>(variables);
        model.put("currentEmail", "admin@example.org");
        model.put("isAdmin", true);
        var application = JakartaServletWebApplication.buildApplication(new MockServletContext());
        var exchange = application.buildExchange(new MockHttpServletRequest(), new MockHttpServletResponse());
        return engine.process(template, new WebContext(exchange, Locale.forLanguageTag("ru"), model));
    }

    private static Map<String, Object> vars(Object... pairs) {
        Map<String, Object> values = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            values.put((String) pairs[i], pairs[i + 1]);
        }
        return values;
    }
}
