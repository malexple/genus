package ru.mcs.genus.archive;

import org.springframework.stereotype.Service;
import ru.mcs.genus.access.AccessException;
import ru.mcs.genus.access.AccessLevel;
import ru.mcs.genus.archive.SelectionRepository.ChildRow;
import ru.mcs.genus.archive.SelectionRepository.ParentRow;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Выбор персон для выгрузки по кровным связям. В выбор попадают только полностью видимые персоны. */
@Service
public class PersonSelectionService {

    private final SelectionRepository repo;

    public PersonSelectionService(SelectionRepository repo) {
        this.repo = repo;
    }

    public Set<UUID> select(int orgId, Map<UUID, AccessLevel> levels, ExportSelection sel) {
        if (levels.get(sel.root()) != AccessLevel.FULL) {
            throw new AccessException("Person not found or not accessible");
        }
        Set<UUID> result = new LinkedHashSet<>();
        result.add(sel.root());

        Set<UUID> firstParents = new HashSet<>();
        Set<UUID> frontier = Set.of(sel.root());
        for (int gen = 1; gen <= sel.ancestorGenerations() && !frontier.isEmpty(); gen++) {
            Set<UUID> next = new HashSet<>();
            for (ParentRow row : repo.parents(orgId, frontier)) {
                if (levels.get(row.parent()) != AccessLevel.FULL) {
                    continue;
                }
                if (gen == 1 && !matchesLine(sel.line(), row.gender())) {
                    continue;
                }
                if (result.add(row.parent())) {
                    next.add(row.parent());
                }
                if (gen == 1) {
                    firstParents.add(row.parent());
                }
            }
            frontier = next;
        }

        frontier = Set.of(sel.root());
        for (int gen = 1; gen <= sel.descendantGenerations() && !frontier.isEmpty(); gen++) {
            Set<UUID> next = new HashSet<>();
            for (ChildRow row : repo.children(orgId, frontier)) {
                if (levels.get(row.child()) == AccessLevel.FULL && result.add(row.child())) {
                    next.add(row.child());
                }
            }
            frontier = next;
        }

        if (sel.siblings()) {
            if (sel.ancestorGenerations() == 0) {
                for (ParentRow row : repo.parents(orgId, Set.of(sel.root()))) {
                    if (levels.get(row.parent()) == AccessLevel.FULL && matchesLine(sel.line(), row.gender())) {
                        firstParents.add(row.parent());
                    }
                }
            }
            for (ChildRow row : repo.children(orgId, firstParents)) {
                if (levels.get(row.child()) == AccessLevel.FULL) {
                    result.add(row.child());
                }
            }
        }
        return result;
    }

    private static boolean matchesLine(ExportSelection.Line line, String gender) {
        return switch (line) {
            case BOTH -> true;
            case PATERNAL -> "male".equals(gender);
            case MATERNAL -> "female".equals(gender);
        };
    }
}
