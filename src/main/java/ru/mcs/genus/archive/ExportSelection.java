package ru.mcs.genus.archive;

import ru.mcs.genus.pivot.model.PivotException;

import java.util.UUID;

/**
 * Что выгружать: корневая персона, поколения предков и потомков, братья и сёстры, линия предков и файлы.
 * Линия применяется к первому поколению предков: отец и его предки или мать и её предки.
 */
public record ExportSelection(UUID root, int ancestorGenerations, int descendantGenerations, boolean siblings,
                              Line line, boolean files) {

    public enum Line {
        BOTH, PATERNAL, MATERNAL
    }

    public ExportSelection {
        if (root == null) {
            throw new PivotException("Root person is required");
        }
        if (ancestorGenerations < 0 || ancestorGenerations > 30 || descendantGenerations < 0
                || descendantGenerations > 30) {
            throw new PivotException("Generations must be between 0 and 30");
        }
        if (line == null) {
            line = Line.BOTH;
        }
    }
}
