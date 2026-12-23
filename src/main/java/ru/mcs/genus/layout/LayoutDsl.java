package ru.mcs.genus.layout;

import ru.mcs.genus.layout.LayoutDto.RelatedList;
import ru.mcs.genus.layout.LayoutDto.Section;
import ru.mcs.genus.pivot.model.PivotException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Текстовое представление раскладки для пошагового редактора.
 * Разделы: строка "[Название | колонок]", далее по одному имени поля в строке.
 * Связанные списки: "Объект.Поле | Название | Колонка1, Колонка2".
 * Строки, начинающиеся с #, игнорируются.
 */
public final class LayoutDsl {

    private LayoutDsl() {
    }

    public static List<Section> parseSections(String text) {
        List<Section> out = new ArrayList<>();
        String title = null;
        int columns = 2;
        List<String> fields = new ArrayList<>();
        for (String raw : lines(text)) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (line.startsWith("[") && line.endsWith("]")) {
                if (title != null) {
                    out.add(new Section(title, columns, List.copyOf(fields)));
                }
                String[] p = line.substring(1, line.length() - 1).split("\\|");
                title = p[0].strip();
                columns = 2;
                if (p.length > 1) {
                    try {
                        columns = Integer.parseInt(p[1].strip());
                    } catch (NumberFormatException e) {
                        throw new PivotException("Invalid column count in: " + line);
                    }
                }
                fields = new ArrayList<>();
            } else {
                if (title == null) {
                    throw new PivotException("Field outside of a section (start with [Section name]): " + line);
                }
                fields.add(line);
            }
        }
        if (title != null) {
            out.add(new Section(title, columns, List.copyOf(fields)));
        }
        return out;
    }

    public static String sectionsToText(List<Section> sections) {
        StringBuilder sb = new StringBuilder();
        for (Section s : sections) {
            sb.append('[').append(s.title()).append(" | ").append(s.columnCount()).append("]\n");
            for (String f : s.fields()) {
                sb.append(f).append('\n');
            }
        }
        return sb.toString();
    }

    public static List<RelatedList> parseRelated(String text) {
        List<RelatedList> out = new ArrayList<>();
        for (String raw : lines(text)) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] p = line.split("\\|");
            if (p.length != 3) {
                throw new PivotException("Expected 'Object.Field | Title | Col1, Col2': " + line);
            }
            String[] target = p[0].strip().split("\\.");
            if (target.length != 2) {
                throw new PivotException("Expected Object.Field before the first '|': " + line);
            }
            List<String> cols = Arrays.stream(p[2].split(",")).map(String::strip).filter(c -> !c.isEmpty()).toList();
            out.add(new RelatedList(target[0].strip(), target[1].strip(), p[1].strip(), cols));
        }
        return out;
    }

    public static String relatedToText(List<RelatedList> lists) {
        return lists == null ? "" : lists.stream()
                .map(r -> r.object() + "." + r.field() + " | " + r.title() + " | " + String.join(", ", r.columns()) + "\n")
                .collect(Collectors.joining());
    }

    private static String[] lines(String text) {
        return text == null ? new String[0] : text.split("\\R");
    }
}
