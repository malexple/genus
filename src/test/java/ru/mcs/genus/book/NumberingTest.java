package ru.mcs.genus.book;

import org.junit.jupiter.api.Test;
import ru.mcs.genus.book.Numbering.Entry;
import ru.mcs.genus.book.Numbering.ParentLink;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NumberingTest {

    private final UUID u = UUID.randomUUID(), f = UUID.randomUUID(), m = UUID.randomUUID();
    private final UUID ff = UUID.randomUUID(), fm = UUID.randomUUID();

    @Test
    void fatherGetsEvenAndMotherOddNumbers() {
        Map<UUID, List<ParentLink>> parents = Map.of(
                u, List.of(new ParentLink(m, "Female"), new ParentLink(f, "Male")),
                f, List.of(new ParentLink(fm, "Female"), new ParentLink(ff, "Male")));
        Map<UUID, Long> n = Numbering.ahnentafel(u, parents, 5);
        assertEquals(1L, n.get(u));
        assertEquals(2L, n.get(f));
        assertEquals(3L, n.get(m));
        assertEquals(4L, n.get(ff));
        assertEquals(5L, n.get(fm));
    }

    @Test
    void generationLimitIsRespected() {
        Map<UUID, List<ParentLink>> parents = Map.of(
                u, List.of(new ParentLink(f, "Male"), new ParentLink(m, "Female")),
                f, List.of(new ParentLink(ff, "Male")));
        assertEquals(3, Numbering.ahnentafel(u, parents, 1).size());
        assertEquals(4, Numbering.ahnentafel(u, parents, 2).size());
    }

    @Test
    void unknownGenderFillsFreeSlots() {
        Map<UUID, List<ParentLink>> parents = Map.of(u, List.of(new ParentLink(f, null), new ParentLink(m, null)));
        Map<UUID, Long> n = Numbering.ahnentafel(u, parents, 1);
        assertEquals(2L, n.get(f));
        assertEquals(3L, n.get(m));
    }

    @Test
    void repeatedAncestorKeepsTheFirstNumber() {
        UUID common = UUID.randomUUID();
        Map<UUID, List<ParentLink>> parents = Map.of(
                u, List.of(new ParentLink(f, "Male"), new ParentLink(m, "Female")),
                f, List.of(new ParentLink(common, "Male")),
                m, List.of(new ParentLink(common, "Male")));
        Map<UUID, Long> n = Numbering.ahnentafel(u, parents, 3);
        assertEquals(4L, n.get(common));
        assertEquals(4, n.size());
    }

    @Test
    void abovilleNumbersFollowDepthFirstOrder() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), a1 = UUID.randomUUID();
        Map<UUID, List<UUID>> children = Map.of(u, List.of(a, b), a, List.of(a1));
        List<Entry> all = Numbering.aboville(u, children, 5);
        assertEquals(List.of("1", "1.1", "1.1.1", "1.2"), all.stream().map(Entry::number).toList());
        assertEquals(List.of(0, 1, 2, 1), all.stream().map(Entry::depth).toList());
        assertEquals(3, Numbering.aboville(u, children, 1).size());
    }

    @Test
    void childSharedByTwoParentsIsListedOnce() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), kid = UUID.randomUUID();
        Map<UUID, List<UUID>> children = Map.of(u, List.of(a, b), a, List.of(kid), b, List.of(kid));
        assertEquals(4, Numbering.aboville(u, children, 5).size());
    }
}
