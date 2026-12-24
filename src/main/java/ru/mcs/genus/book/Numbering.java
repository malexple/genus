package ru.mcs.genus.book;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Нумерация предков по системе Зосы - Страдоница и потомков по д'Абовилю. */
public final class Numbering {

    private Numbering() {
    }

    public record ParentLink(UUID parent, String gender) {
    }

    /** Корень имеет номер 1, отец n получает 2n, мать 2n+1; предок, встреченный повторно, сохраняет первый номер. */
    public static Map<UUID, Long> ahnentafel(UUID root, Map<UUID, List<ParentLink>> parents, int generations) {
        Map<UUID, Long> numbers = new LinkedHashMap<>();
        numbers.put(root, 1L);
        Deque<UUID> queue = new ArrayDeque<>();
        Map<UUID, Integer> depth = new HashMap<>();
        queue.add(root);
        depth.put(root, 0);
        while (!queue.isEmpty()) {
            UUID p = queue.poll();
            int gen = depth.get(p);
            if (gen >= generations) {
                continue;
            }
            long n = numbers.get(p);
            boolean fatherTaken = false;
            boolean motherTaken = false;
            List<ParentLink> ps = new ArrayList<>(parents.getOrDefault(p, List.of()));
            ps.sort((a, b) -> Integer.compare(rank(a.gender()), rank(b.gender())));
            for (ParentLink link : ps) {
                boolean father;
                if ("male".equalsIgnoreCase(link.gender())) {
                    father = true;
                } else if ("female".equalsIgnoreCase(link.gender())) {
                    father = false;
                } else {
                    father = !fatherTaken;
                }
                if (father ? fatherTaken : motherTaken) {
                    continue;
                }
                if (father) {
                    fatherTaken = true;
                } else {
                    motherTaken = true;
                }
                if (!numbers.containsKey(link.parent())) {
                    numbers.put(link.parent(), father ? 2 * n : 2 * n + 1);
                    depth.put(link.parent(), gen + 1);
                    queue.add(link.parent());
                }
            }
        }
        return numbers;
    }

    private static int rank(String gender) {
        return "male".equalsIgnoreCase(gender) ? 0 : "female".equalsIgnoreCase(gender) ? 1 : 2;
    }

    /** Список строк в порядке обхода в глубину: 1, 1.1, 1.1.1, 1.2 ... Дети уже должны быть упорядочены. */
    public static List<Entry> aboville(UUID root, Map<UUID, List<UUID>> children, int generations) {
        List<Entry> out = new ArrayList<>();
        walk(root, "1", 0, children, generations, out, new HashMap<>());
        return out;
    }

    public record Entry(UUID guid, String number, int depth) {
    }

    private static void walk(UUID p, String number, int depth, Map<UUID, List<UUID>> children, int generations,
                             List<Entry> out, Map<UUID, Boolean> seen) {
        if (seen.put(p, true) != null) {
            return;
        }
        out.add(new Entry(p, number, depth));
        if (depth >= generations) {
            return;
        }
        int i = 1;
        for (UUID c : children.getOrDefault(p, List.of())) {
            if (!seen.containsKey(c)) {
                walk(c, number + "." + i++, depth + 1, children, generations, out, seen);
            }
        }
    }
}
