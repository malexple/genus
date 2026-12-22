package ru.mcs.genus.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "genus")
public record GenusProperties(int defaultOrgId, Files files, Locale locale) {

    public record Files(String root) {
    }

    public record Locale(String defaultLocale, String supported) {
    }
}
