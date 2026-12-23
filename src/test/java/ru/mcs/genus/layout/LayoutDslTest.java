package ru.mcs.genus.layout;

import org.junit.jupiter.api.Test;
import ru.mcs.genus.layout.LayoutDto.RelatedList;
import ru.mcs.genus.layout.LayoutDto.Section;
import ru.mcs.genus.pivot.model.PivotException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LayoutDslTest {

    @Test
    void sectionsRoundTrip() {
        List<Section> sections = List.of(new Section("Основное", 2, List.of("PrimaryName", "Gender")),
                new Section("Описание", 1, List.of("Biography")));
        String text = LayoutDsl.sectionsToText(sections);
        assertEquals(sections, LayoutDsl.parseSections(text));
    }

    @Test
    void relatedRoundTrip() {
        List<RelatedList> lists = List.of(new RelatedList("Fact", "Person", "Факты", List.of("FactType", "Date")));
        assertEquals(lists, LayoutDsl.parseRelated(LayoutDsl.relatedToText(lists)));
    }

    @Test
    void commentsAndBlankLinesAreIgnored() {
        List<Section> s = LayoutDsl.parseSections("# заметка\n\n[Раздел]\nA\n\nB\n");
        assertEquals(1, s.size());
        assertEquals(List.of("A", "B"), s.get(0).fields());
        assertEquals(2, s.get(0).columnCount());
    }

    @Test
    void malformedInputIsRejected() {
        assertThrows(PivotException.class, () -> LayoutDsl.parseSections("Field without section"));
        assertThrows(PivotException.class, () -> LayoutDsl.parseSections("[A | x]\nF"));
        assertThrows(PivotException.class, () -> LayoutDsl.parseRelated("Fact.Person | only two"));
        assertThrows(PivotException.class, () -> LayoutDsl.parseRelated("Fact | Title | A"));
    }
}
