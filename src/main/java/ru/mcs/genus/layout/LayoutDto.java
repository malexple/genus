package ru.mcs.genus.layout;

import java.util.List;

public final class LayoutDto {

    private LayoutDto() {
    }

    public record Section(String title, Integer columns, List<String> fields) {
        public int columnCount() {
            return columns == null || columns < 1 || columns > 3 ? 2 : columns;
        }
    }

    public record RelatedList(String object, String field, String title, List<String> columns) {
    }

    public record Definition(List<Section> sections, List<RelatedList> relatedLists) {
    }

    public record LayoutInfo(String name, String label, Definition definition) {
    }

    public record AssignmentInfo(int assignmentId, String layout, String recordType, String role) {
    }
}
