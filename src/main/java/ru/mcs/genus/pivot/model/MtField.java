package ru.mcs.genus.pivot.model;

public record MtField(int fieldId, int orgId, int objId, String fieldName, String label,
                      FieldType type, int fieldNum, boolean indexed, boolean unique, boolean required,
                      Integer referenceObjId, Integer gvsId, Integer length) {
}
