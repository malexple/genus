package ru.mcs.genus.pivot.codec;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import ru.mcs.genus.pivot.model.IndexRow;
import ru.mcs.genus.pivot.model.MtField;
import ru.mcs.genus.pivot.model.PivotException;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Единая точка преобразования значений слотов: валидация и нормализация по типу поля,
 * а также построение строк типизированного индекса (mt_indexes).
 *
 * Форматы в слоте: geopoint "lat,lon"; address JSON с ключами street, city, region,
 * postalCode, country, lat, lon; multipicklist "a;b;c"; date ISO yyyy-MM-dd;
 * datetime ISO-8601 с оффсетом.
 *
 * sub_key в индексе: 0 скаляр/значение multipicklist; 1 lat; 2 lon; 3 city; 4 country.
 */
public final class ValueCodec {

    public static final int MAX_SLOT_LENGTH = 4000;
    private static final int MAX_INDEX_STRING = 1000;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> ADDRESS_KEYS =
            Set.of("street", "city", "region", "postalCode", "country", "lat", "lon");

    private ValueCodec() {
    }

    public static String normalize(MtField f, String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String v = raw.strip();
        String result = switch (f.type()) {
            case TEXT, LONGTEXT, PICKLIST, PHONE -> v;
            case EMAIL -> {
                if (!v.contains("@")) {
                    throw invalid(f, "not an email");
                }
                yield v;
            }
            case URL -> {
                try {
                    URI.create(v);
                } catch (IllegalArgumentException e) {
                    throw invalid(f, "not a URL");
                }
                yield v;
            }
            case NUMBER -> {
                try {
                    yield new BigDecimal(v).toPlainString();
                } catch (NumberFormatException e) {
                    throw invalid(f, "not a number");
                }
            }
            case DATE -> {
                try {
                    yield LocalDate.parse(v).toString();
                } catch (DateTimeParseException e) {
                    throw invalid(f, "expected yyyy-MM-dd");
                }
            }
            case DATETIME -> {
                try {
                    yield OffsetDateTime.parse(v).toString();
                } catch (DateTimeParseException e) {
                    throw invalid(f, "expected ISO-8601 datetime with offset");
                }
            }
            case BOOLEAN -> {
                if (v.equalsIgnoreCase("true") || v.equalsIgnoreCase("false")) {
                    yield v.toLowerCase(Locale.ROOT);
                }
                throw invalid(f, "expected true/false");
            }
            case MULTIPICKLIST -> {
                List<String> parts = splitMulti(v);
                yield parts.isEmpty() ? null : String.join(";", parts);
            }
            case LOOKUP -> {
                try {
                    yield UUID.fromString(v).toString();
                } catch (IllegalArgumentException e) {
                    throw invalid(f, "expected UUID");
                }
            }
            case GEOPOINT -> normalizeGeo(f, v);
            case ADDRESS -> normalizeAddress(f, v);
        };
        if (result == null) {
            return null;
        }
        int limit = f.length() != null ? Math.min(f.length(), MAX_SLOT_LENGTH) : MAX_SLOT_LENGTH;
        if (result.length() > limit) {
            throw invalid(f, "longer than " + limit);
        }
        return result;
    }

    public static List<String> splitMulti(String v) {
        return Arrays.stream(v.split(";"))
                .map(String::strip)
                .filter(s -> !s.isEmpty())
                .distinct()
                .toList();
    }

    public static List<IndexRow> indexRows(MtField f, String value) {
        if (value == null) {
            return List.of();
        }
        int n = f.fieldNum();
        List<IndexRow> rows = new ArrayList<>();
        switch (f.type()) {
            case LONGTEXT -> {
            }
            case NUMBER -> rows.add(IndexRow.num(n, 0, new BigDecimal(value)));
            case DATE -> rows.add(IndexRow.date(n, 0,
                    LocalDate.parse(value).atStartOfDay(ZoneOffset.UTC).toOffsetDateTime()));
            case DATETIME -> rows.add(IndexRow.date(n, 0, OffsetDateTime.parse(value)));
            case MULTIPICKLIST -> splitMulti(value).forEach(p -> rows.add(IndexRow.str(n, 0, idx(p))));
            case GEOPOINT -> {
                String[] p = value.split(",");
                rows.add(IndexRow.num(n, 1, new BigDecimal(p[0])));
                rows.add(IndexRow.num(n, 2, new BigDecimal(p[1])));
            }
            case ADDRESS -> {
                Map<String, String> a = readAddress(value);
                if (a.containsKey("lat")) rows.add(IndexRow.num(n, 1, new BigDecimal(a.get("lat"))));
                if (a.containsKey("lon")) rows.add(IndexRow.num(n, 2, new BigDecimal(a.get("lon"))));
                if (a.containsKey("city")) rows.add(IndexRow.str(n, 3, idx(a.get("city"))));
                if (a.containsKey("country")) rows.add(IndexRow.str(n, 4, idx(a.get("country"))));
            }
            default -> rows.add(IndexRow.str(n, 0, idx(value)));
        }
        return rows;
    }

    private static String idx(String s) {
        String v = s.toLowerCase(Locale.ROOT).strip();
        return v.length() > MAX_INDEX_STRING ? v.substring(0, MAX_INDEX_STRING) : v;
    }

    private static String normalizeGeo(MtField f, String v) {
        String[] p = v.split(",");
        if (p.length != 2) {
            throw invalid(f, "expected 'lat,lon'");
        }
        return coord(f, p[0], 90) + "," + coord(f, p[1], 180);
    }

    private static String coord(MtField f, String s, int max) {
        BigDecimal d;
        try {
            d = new BigDecimal(s.strip());
        } catch (NumberFormatException e) {
            throw invalid(f, "coordinate is not a number");
        }
        if (d.abs().compareTo(BigDecimal.valueOf(max)) > 0) {
            throw invalid(f, "coordinate out of range +-" + max);
        }
        return d.stripTrailingZeros().toPlainString();
    }

    private static String normalizeAddress(MtField f, String v) {
        Map<String, Object> raw;
        try {
            raw = JSON.readValue(v, new TypeReference<Map<String, Object>>() {
            });
        } catch (JsonProcessingException e) {
            throw invalid(f, "not a JSON object");
        }
        Map<String, String> out = new TreeMap<>();
        for (Map.Entry<String, Object> e : raw.entrySet()) {
            if (!ADDRESS_KEYS.contains(e.getKey())) {
                throw invalid(f, "unknown address key " + e.getKey());
            }
            if (e.getValue() == null) {
                continue;
            }
            String s = String.valueOf(e.getValue()).strip();
            if (s.isEmpty()) {
                continue;
            }
            if (e.getKey().equals("lat")) {
                s = coord(f, s, 90);
            } else if (e.getKey().equals("lon")) {
                s = coord(f, s, 180);
            }
            out.put(e.getKey(), s);
        }
        if (out.isEmpty()) {
            return null;
        }
        try {
            return JSON.writeValueAsString(out);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Map<String, String> readAddress(String json) {
        try {
            return JSON.readValue(json, new TypeReference<Map<String, String>>() {
            });
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static PivotException invalid(MtField f, String why) {
        return new PivotException("Field " + f.fieldName() + " (" + f.type().apiName() + "): " + why);
    }
}
