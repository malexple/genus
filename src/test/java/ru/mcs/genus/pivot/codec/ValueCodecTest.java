package ru.mcs.genus.pivot.codec;

import org.junit.jupiter.api.Test;
import ru.mcs.genus.pivot.model.FieldType;
import ru.mcs.genus.pivot.model.IndexRow;
import ru.mcs.genus.pivot.model.MtField;
import ru.mcs.genus.pivot.model.PivotException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ValueCodecTest {

    private static MtField field(FieldType type) {
        return new MtField(1, 1, 1, "F", "F", type, 3, true, false, false, null, null, null);
    }

    @Test
    void blankBecomesNull() {
        assertNull(ValueCodec.normalize(field(FieldType.TEXT), "   "));
    }

    @Test
    void multipicklistIsNormalizedAndIndexedPerValue() {
        MtField f = field(FieldType.MULTIPICKLIST);
        String v = ValueCodec.normalize(f, " writer; soldier ;writer;; poet ");
        assertEquals("writer;soldier;poet", v);
        List<IndexRow> rows = ValueCodec.indexRows(f, v);
        assertEquals(3, rows.size());
        assertEquals("soldier", rows.get(1).stringValue());
    }

    @Test
    void geopointIsNormalizedAndSplitIntoTwoIndexRows() {
        MtField f = field(FieldType.GEOPOINT);
        String v = ValueCodec.normalize(f, "54.5293, 36.2754");
        assertEquals("54.5293,36.2754", v);
        List<IndexRow> rows = ValueCodec.indexRows(f, v);
        assertEquals(2, rows.size());
        assertEquals(1, rows.get(0).subKey());
        assertEquals(2, rows.get(1).subKey());
    }

    @Test
    void geopointOutOfRangeFails() {
        assertThrows(PivotException.class, () -> ValueCodec.normalize(field(FieldType.GEOPOINT), "100,10"));
    }

    @Test
    void addressKeysAreSortedAndCoordinatesIndexed() {
        MtField f = field(FieldType.ADDRESS);
        String v = ValueCodec.normalize(f, "{\"lon\":\"36.2754\",\"city\":\"Kaluga\",\"lat\":\"54.5293\"}");
        assertEquals("{\"city\":\"Kaluga\",\"lat\":\"54.5293\",\"lon\":\"36.2754\"}", v);
        assertEquals(3, ValueCodec.indexRows(f, v).size());
    }

    @Test
    void invalidDateFails() {
        assertThrows(PivotException.class, () -> ValueCodec.normalize(field(FieldType.DATE), "1850-13-01"));
    }

    @Test
    void numberKeepsPlainForm() {
        assertEquals("12.50", ValueCodec.normalize(field(FieldType.NUMBER), "12.50"));
    }
}
