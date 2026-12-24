package ru.mcs.genus.search;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mcs.genus.access.AccessLevel;
import ru.mcs.genus.access.PersonDirectoryRepository;
import ru.mcs.genus.access.VisibilityService;
import ru.mcs.genus.pivot.model.PivotException;
import ru.mcs.genus.pivot.repo.MetadataRepository;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Поиск персон среди видимых пользователю: по имени (все слова) и необязательно по годам рождения. */
@Service
public class PersonSearchService {

    public record Hit(UUID guid, String name, AccessLevel level, Integer birthYear) {
    }

    public record SearchResult(List<Hit> hits, boolean truncated) {
    }

    static final int MAX_RESULTS = 200;
    private static final int CHUNK = 5000;
    private static final int MAX_TOKENS = 6;

    private final VisibilityService visibility;
    private final SearchRepository search;
    private final PersonDirectoryRepository directory;
    private final MetadataRepository meta;

    public PersonSearchService(VisibilityService visibility, SearchRepository search,
                               PersonDirectoryRepository directory, MetadataRepository meta) {
        this.visibility = visibility;
        this.search = search;
        this.directory = directory;
        this.meta = meta;
    }

    @Transactional(readOnly = true)
    public SearchResult search(int orgId, UUID userId, String query, Integer birthFrom, Integer birthTo) {
        List<String> tokens = tokens(query);
        if (birthFrom != null && (birthFrom < 1 || birthFrom > 3000) || birthTo != null && (birthTo < 1 || birthTo > 3000)) {
            throw new PivotException("Year must be between 1 and 3000");
        }
        if (birthFrom != null && birthTo != null && birthFrom > birthTo) {
            throw new PivotException("The first year must not be after the last year");
        }
        if (tokens.isEmpty() && birthFrom == null && birthTo == null) {
            return new SearchResult(List.of(), false);
        }
        OffsetDateTime from = birthFrom == null ? null : OffsetDateTime.of(birthFrom, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime to = birthTo == null ? null : OffsetDateTime.of(birthTo + 1, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);

        Map<UUID, AccessLevel> levels = visibility.visibility(orgId, userId);
        List<UUID> visible = new ArrayList<>(levels.keySet());
        List<UUID> found = new ArrayList<>();
        boolean truncated = false;
        for (int i = 0; i < visible.size() && !truncated; i += CHUNK) {
            List<UUID> chunk = visible.subList(i, Math.min(i + CHUNK, visible.size()));
            int room = MAX_RESULTS + 1 - found.size();
            found.addAll(search.matches(orgId, new ArrayList<>(chunk), tokens, from, to, room));
            truncated = found.size() > MAX_RESULTS;
        }
        if (truncated) {
            found = new ArrayList<>(found.subList(0, MAX_RESULTS));
        }
        int personObj = meta.findObject(orgId, "Person").orElseThrow().objId();
        Map<UUID, String> names = directory.names(orgId, personObj, found);
        Map<UUID, OffsetDateTime> births = search.birthDates(orgId, found);
        List<Hit> hits = new ArrayList<>();
        for (UUID g : found) {
            OffsetDateTime b = births.get(g);
            hits.add(new Hit(g, names.getOrDefault(g, ""), levels.get(g), b == null ? null : b.getYear()));
        }
        hits.sort(Comparator.comparing(Hit::name, String.CASE_INSENSITIVE_ORDER));
        return new SearchResult(hits, truncated);
    }

    static List<String> tokens(String query) {
        if (query == null) {
            return List.of();
        }
        if (query.length() > 100) {
            throw new PivotException("The search text is too long");
        }
        return Arrays.stream(query.toLowerCase(Locale.ROOT).replace('ё', 'е').split("\\s+"))
                .map(String::strip)
                .filter(s -> !s.isEmpty())
                .limit(MAX_TOKENS)
                .toList();
    }
}
