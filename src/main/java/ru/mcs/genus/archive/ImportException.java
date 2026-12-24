package ru.mcs.genus.archive;

import java.util.List;

public class ImportException extends RuntimeException {

    private final List<String> errors;

    public ImportException(List<String> errors) {
        super("Import failed: " + (errors.isEmpty() ? "unknown error" : errors.get(0)));
        this.errors = List.copyOf(errors);
    }

    public List<String> errors() {
        return errors;
    }
}
