package ru.mcs.genus.access;

/** Порядок важен: меньший ordinal означает более полный доступ. */
public enum AccessLevel {
    FULL,
    LIMITED_PARTNER,
    LIMITED_PARENT
}
