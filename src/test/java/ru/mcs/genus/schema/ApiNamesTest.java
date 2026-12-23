package ru.mcs.genus.schema;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ApiNamesTest {

    @Test
    void transliteratesRussianLabels() {
        assertEquals("DataKreshcheniya", ApiNames.fromLabel("Дата крещения"));
        assertEquals("Artefakt", ApiNames.fromLabel("Артефакт"));
    }

    @Test
    void keepsLatinAndDigits() {
        assertEquals("BirthDate", ApiNames.fromLabel("birth date"));
        assertEquals("F2ndName", ApiNames.fromLabel("2nd name"));
        assertEquals("", ApiNames.fromLabel("???"));
    }
}
