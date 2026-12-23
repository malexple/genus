package ru.mcs.genus.pivot.model;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record IndexRow(int fieldNum, int subKey, String stringValue, BigDecimal numValue,
                       OffsetDateTime dateValue) {

    public static IndexRow str(int fieldNum, int subKey, String value) {
        return new IndexRow(fieldNum, subKey, value, null, null);
    }

    public static IndexRow num(int fieldNum, int subKey, BigDecimal value) {
        return new IndexRow(fieldNum, subKey, null, value, null);
    }

    public static IndexRow date(int fieldNum, int subKey, OffsetDateTime value) {
        return new IndexRow(fieldNum, subKey, null, null, value);
    }
}
