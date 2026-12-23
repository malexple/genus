package ru.mcs.genus.schema;

import ru.mcs.genus.pivot.model.FieldType;

import java.util.List;
import java.util.Map;

public final class SchemaDto {

    private SchemaDto() {
    }

    public record PickValue(int valueId, String apiName, boolean active, Map<String, String> labels) {
    }

    public record FieldInfo(int fieldId, String name, String label, String type, int slot, boolean indexed,
                            boolean unique, boolean required, boolean custom, String referenceObject,
                            String globalValueSet, Integer length, String helpText, List<PickValue> values) {
    }

    public record ObjectSummary(int objId, String name, String label, String pluralLabel, String description,
                                boolean custom, boolean active, int fieldCount) {
        public int freeSlots() {
            return 50 - fieldCount;
        }
    }

    public record ObjectDetail(ObjectSummary summary, List<FieldInfo> fields) {
    }

    public record FieldRequest(String fieldName, String label, FieldType type, boolean required, boolean indexed,
                               boolean unique, Integer length, String referenceObject, String globalValueSet,
                               List<String> picklistValues, String helpText) {
    }

    public record FieldUpdate(String label, String helpText, Boolean required, Integer length, Boolean indexed) {
    }

    public record ValueDef(String apiName, Map<String, String> labels) {
    }

    public record GlobalSetInfo(String name, String label, int valueCount) {
    }
}
