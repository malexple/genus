package ru.mcs.genus.schema;

import java.util.Locale;
import java.util.Map;

/** Строит API-имя из подписи: «Дата крещения» -> DataKresheniya. */
public final class ApiNames {

    private static final Map<Character, String> TRANSLIT = Map.ofEntries(
            Map.entry('а', "a"), Map.entry('б', "b"), Map.entry('в', "v"), Map.entry('г', "g"),
            Map.entry('д', "d"), Map.entry('е', "e"), Map.entry('ё', "yo"), Map.entry('ж', "zh"),
            Map.entry('з', "z"), Map.entry('и', "i"), Map.entry('й', "y"), Map.entry('к', "k"),
            Map.entry('л', "l"), Map.entry('м', "m"), Map.entry('н', "n"), Map.entry('о', "o"),
            Map.entry('п', "p"), Map.entry('р', "r"), Map.entry('с', "s"), Map.entry('т', "t"),
            Map.entry('у', "u"), Map.entry('ф', "f"), Map.entry('х', "kh"), Map.entry('ц', "ts"),
            Map.entry('ч', "ch"), Map.entry('ш', "sh"), Map.entry('щ', "shch"), Map.entry('ъ', ""),
            Map.entry('ы', "y"), Map.entry('ь', ""), Map.entry('э', "e"), Map.entry('ю', "yu"),
            Map.entry('я', "ya"));

    private ApiNames() {
    }

    public static String fromLabel(String label) {
        if (label == null) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        StringBuilder token = new StringBuilder();
        for (char c : label.toLowerCase(Locale.ROOT).toCharArray()) {
            String t = TRANSLIT.get(c);
            if (t != null) {
                token.append(t);
            } else if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                token.append(c);
            } else {
                flush(token, out);
            }
        }
        flush(token, out);
        String name = out.toString();
        if (name.isEmpty()) {
            return "";
        }
        if (Character.isDigit(name.charAt(0))) {
            name = "F" + name;
        }
        return name.length() > 64 ? name.substring(0, 64) : name;
    }

    private static void flush(StringBuilder token, StringBuilder out) {
        if (token.length() > 0) {
            out.append(Character.toUpperCase(token.charAt(0))).append(token, 1, token.length());
            token.setLength(0);
        }
    }
}
