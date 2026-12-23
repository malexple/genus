package ru.mcs.genus.pivot.model;

public record MtObject(int objId, int orgId, String objName, String label, String pluralLabel,
                       boolean custom, boolean active) {
}
