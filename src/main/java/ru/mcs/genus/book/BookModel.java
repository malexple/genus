package ru.mcs.genus.book;

import ru.mcs.genus.archive.ArchiveExportService.ExportPlan;
import ru.mcs.genus.archive.ExportSelection;

import java.util.List;
import java.util.UUID;

/** Данные и параметры PDF-книги. */
public final class BookModel {

    private BookModel() {
    }

    public enum Detail {
        BRIEF, FULL
    }

    /** Что вложить в PDF для обратной загрузки: ничего, данные без файлов или данные с файлами. */
    public enum Embed {
        NONE, DATA, FULL
    }

    public record BookOptions(ExportSelection selection, String title, Detail detail, boolean includeLimited,
                              boolean photos, Embed embed) {
    }

    public record Relative(String label, String text, UUID target) {
    }

    public record DocBlock(String title, String text) {
    }

    public record Card(UUID guid, String name, String numbers, String years, String gender, String summary,
                       String biography, List<String> altNames, List<String> facts, List<String> events,
                       List<Relative> relatives, List<DocBlock> documents, List<String> sources, String photoKey) {
    }

    public record AncestorRow(long number, UUID guid, String name, String years, String birthPlace) {
    }

    public record DescendantRow(String number, int depth, UUID guid, String name, String years) {
    }

    public record BookData(String title, String subtitle, String generatedOn, Detail detail, List<AncestorRow> ancestors,
                           List<DescendantRow> descendants, List<Card> cards, ExportPlan archivePlan) {
    }
}
