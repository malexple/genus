package ru.mcs.genus.pivot.model;

import java.util.Arrays;

public enum FieldType {
    TEXT("text"),
    LONGTEXT("longtext"),
    NUMBER("number"),
    DATE("date"),
    DATETIME("datetime"),
    BOOLEAN("boolean"),
    PICKLIST("picklist"),
    MULTIPICKLIST("multipicklist"),
    LOOKUP("lookup"),
    EMAIL("email"),
    URL("url"),
    PHONE("phone"),
    GEOPOINT("geopoint"),
    ADDRESS("address");

    private final String apiName;

    FieldType(String apiName) {
        this.apiName = apiName;
    }

    public String apiName() {
        return apiName;
    }

    public static FieldType fromApi(String apiName) {
        return Arrays.stream(values())
                .filter(t -> t.apiName.equals(apiName))
                .findFirst()
                .orElseThrow(() -> new PivotException("Unknown field type: " + apiName));
    }
}
