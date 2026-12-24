package ru.mcs.genus.book;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mcs.genus.access.AccessLevel;
import ru.mcs.genus.access.PersonDirectoryRepository;
import ru.mcs.genus.access.VisibilityService;
import ru.mcs.genus.archive.ArchiveExportService;
import ru.mcs.genus.archive.ArchiveExportService.ExportPlan;
import ru.mcs.genus.archive.ArchiveModel.AttachmentLine;
import ru.mcs.genus.archive.ArchiveModel.Manifest;
import ru.mcs.genus.archive.ArchiveModel.RecordLine;
import ru.mcs.genus.archive.ExportSelection;
import ru.mcs.genus.book.BookModel.AncestorRow;
import ru.mcs.genus.book.BookModel.BookData;
import ru.mcs.genus.book.BookModel.BookOptions;
import ru.mcs.genus.book.BookModel.Card;
import ru.mcs.genus.book.BookModel.DescendantRow;
import ru.mcs.genus.book.BookModel.DocBlock;
import ru.mcs.genus.book.BookModel.Detail;
import ru.mcs.genus.book.BookModel.Embed;
import ru.mcs.genus.book.BookModel.Relative;
import ru.mcs.genus.book.BookRepository.Edge;
import ru.mcs.genus.book.Numbering.ParentLink;
import ru.mcs.genus.pivot.repo.MetadataRepository;
import ru.mcs.genus.schema.SchemaDto.PickValue;
import ru.mcs.genus.schema.SchemaRepository;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Собирает данные книги из того же набора записей, что и выгрузка .genus: в книгу попадает только то, что
 * пользователь вправе читать. Люди с ограниченным доступом (родственники за пределами выбора) показываются
 * только именем и только если это явно разрешено параметрами.
 */
@Service
public class BookDataService {

    private static final List<String> LABELLED_SETS = List.of("Gender", "FactType", "EventType", "EventRoleType",
            "NameType", "DocumentType", "ResourceType");
    private static final Pattern YEAR = Pattern.compile("(\\d{4})");
    private static final DateTimeFormatter RU_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private final ArchiveExportService export;
    private final VisibilityService visibility;
    private final BookRepository repo;
    private final PersonDirectoryRepository directory;
    private final MetadataRepository meta;
    private final SchemaRepository schema;

    public BookDataService(ArchiveExportService export, VisibilityService visibility, BookRepository repo,
                           PersonDirectoryRepository directory, MetadataRepository meta, SchemaRepository schema) {
        this.export = export;
        this.visibility = visibility;
        this.repo = repo;
        this.directory = directory;
        this.meta = meta;
        this.schema = schema;
    }

    @Transactional(readOnly = true)
    public BookData prepare(int orgId, UUID userId, BookOptions o) {
        ExportSelection s0 = o.selection();
        boolean needFiles = o.photos() || o.embed() == Embed.FULL;
        ExportPlan plan = export.prepare(orgId, userId, new ExportSelection(s0.root(), s0.ancestorGenerations(),
                s0.descendantGenerations(), s0.siblings(), s0.line(), needFiles));
        Map<UUID, AccessLevel> levels = visibility.visibility(orgId, userId);
        Labels labels = new Labels(orgId);
        Index idx = new Index(plan.records());

        Set<UUID> personSet = new LinkedHashSet<>();
        Map<UUID, RecordLine> personLine = new HashMap<>();
        for (RecordLine p : idx.of("Person")) {
            UUID g = UUID.fromString(p.guid());
            personSet.add(g);
            personLine.put(g, p);
        }

        Map<UUID, List<ParentLink>> parents = new HashMap<>();
        Map<UUID, List<UUID>> children = new HashMap<>();
        for (RecordLine r : idx.of("Relationship")) {
            if (!"ParentChild".equalsIgnoreCase(v(r, "RelType"))) {
                continue;
            }
            UUID parent = uuid(v(r, "Person1"));
            UUID child = uuid(v(r, "Person2"));
            if (parent == null || child == null || !personSet.contains(parent) || !personSet.contains(child)) {
                continue;
            }
            parents.computeIfAbsent(child, k -> new ArrayList<>()).add(new ParentLink(parent, v(personLine.get(parent), "Gender")));
            children.computeIfAbsent(parent, k -> new ArrayList<>()).add(child);
        }
        Map<UUID, List<RecordLine>> factsOf = new HashMap<>();
        for (RecordLine f : idx.of("Fact")) {
            UUID p = uuid(v(f, "Person"));
            if (p != null) {
                factsOf.computeIfAbsent(p, k -> new ArrayList<>()).add(f);
            }
        }
        for (List<UUID> list : children.values()) {
            list.sort(Comparator.comparing((UUID c) -> sortKey(factsOf.get(c), idx)).thenComparing(c -> name(personLine.get(c))));
        }

        UUID root = s0.root();
        Map<UUID, Long> ahn = Numbering.ahnentafel(root, parents, s0.ancestorGenerations());
        List<Numbering.Entry> abo = Numbering.aboville(root, children, s0.descendantGenerations());
        Map<UUID, String> aboNumber = new HashMap<>();
        abo.forEach(e -> aboNumber.put(e.guid(), e.number()));

        List<UUID> order = new ArrayList<>();
        order.add(root);
        ahn.entrySet().stream().filter(e -> !e.getKey().equals(root))
                .sorted(Map.Entry.comparingByValue()).forEach(e -> order.add(e.getKey()));
        abo.stream().filter(e -> !e.guid().equals(root) && !order.contains(e.guid())).forEach(e -> order.add(e.guid()));
        personSet.stream().filter(g -> !order.contains(g))
                .sorted(Comparator.comparing(g -> name(personLine.get(g)), String.CASE_INSENSITIVE_ORDER))
                .forEach(order::add);

        Map<UUID, List<Edge>> edgesOf = new HashMap<>();
        Set<UUID> outside = new HashSet<>();
        for (Edge e : repo.edgesOf(orgId, personSet)) {
            for (UUID p : List.of(e.person1(), e.person2())) {
                if (personSet.contains(p)) {
                    edgesOf.computeIfAbsent(p, k -> new ArrayList<>()).add(e);
                } else if (o.includeLimited() && levels.containsKey(p)) {
                    outside.add(p);
                }
            }
        }
        Map<UUID, String> outsideNames = outside.isEmpty() ? Map.of()
                : directory.names(orgId, meta.findObject(orgId, "Person").orElseThrow().objId(), List.copyOf(outside));

        Map<String, String> photoKeys = new HashMap<>();
        Map<String, AttachmentLine> bestPhoto = new HashMap<>();
        for (AttachmentLine a : plan.attachments()) {
            if (!"PHOTO".equals(a.kind()) || !o.photos()) {
                continue;
            }
            AttachmentLine cur = bestPhoto.get(a.record());
            if (cur == null || (a.primary() && !cur.primary())) {
                bestPhoto.put(a.record(), a);
            }
        }
        bestPhoto.forEach((rec, a) -> photoKeys.put(rec, plan.storageKeys().get(a.entry())));

        List<Card> cards = new ArrayList<>();
        for (UUID g : order) {
            cards.add(card(g, personLine.get(g), idx, labels, factsOf.getOrDefault(g, List.of()), ahn.get(g),
                    aboNumber.get(g), edgesOf.getOrDefault(g, List.of()), personSet, personLine, outsideNames,
                    photoKeys.get(g.toString()), o.detail() == Detail.FULL));
        }

        List<AncestorRow> ancestors = new ArrayList<>();
        ahn.entrySet().stream().sorted(Map.Entry.comparingByValue()).forEach(e -> {
            RecordLine p = personLine.get(e.getKey());
            ancestors.add(new AncestorRow(e.getValue(), e.getKey(), name(p), years(factsOf.get(e.getKey()), idx),
                    placeOf(first(factsOf.get(e.getKey()), "Birth"), idx)));
        });
        List<DescendantRow> descendants = new ArrayList<>();
        for (Numbering.Entry e : abo) {
            RecordLine p = personLine.get(e.guid());
            descendants.add(new DescendantRow(e.number(), e.depth(), e.guid(), name(p), years(factsOf.get(e.guid()), idx)));
        }

        String title = o.title() == null || o.title().isBlank() ? "Родословная: " + name(personLine.get(root)) : o.title().strip();
        String subtitle = personSet.size() + " " + plural(personSet.size(), "персона", "персоны", "персон");
        ExportPlan archive = switch (o.embed()) {
            case NONE -> null;
            case FULL -> plan;
            case DATA -> new ExportPlan(plan.fileName(), new Manifest(plan.manifest().format(), plan.manifest().version(),
                    plan.manifest().createdAt(), plan.manifest().app(), plan.manifest().counts(), 0,
                    plan.manifest().droppedLinks()), plan.schema(), plan.records(), List.of(), Map.of());
        };
        return new BookData(title, subtitle, LocalDate.now().format(RU_DATE), o.detail(), ancestors, descendants, cards, archive);
    }

    private Card card(UUID guid, RecordLine p, Index idx, Labels labels, List<RecordLine> facts, Long ahnNumber,
                      String aboNumber, List<Edge> edges, Set<UUID> personSet, Map<UUID, RecordLine> personLine,
                      Map<UUID, String> outsideNames, String photoKey, boolean full) {
        List<String> numbers = new ArrayList<>();
        if (ahnNumber != null) {
            numbers.add("предок № " + ahnNumber);
        }
        if (aboNumber != null) {
            numbers.add("потомок " + aboNumber);
        }

        List<RecordLine> sortedFacts = new ArrayList<>(facts);
        sortedFacts.sort(Comparator.comparing((RecordLine f) -> nz(v(f, "Date"))).thenComparing(f -> nz(v(f, "FactType"))));
        List<String> factLines = new ArrayList<>();
        for (RecordLine f : sortedFacts) {
            String type = v(f, "FactType");
            if (!full && !("Birth".equals(type) || "Death".equals(type))) {
                continue;
            }
            factLines.add(describeFact(f, idx, labels));
        }

        List<String> altNames = new ArrayList<>();
        List<String> events = new ArrayList<>();
        List<DocBlock> docs = new ArrayList<>();
        List<String> sources = new ArrayList<>();
        if (full) {
            for (RecordLine n : idx.of("Name")) {
                if (guid.toString().equals(v(n, "Person")) && v(n, "FullText") != null
                        && !v(n, "FullText").equals(v(p, "PrimaryName"))) {
                    String type = labels.label("NameType", v(n, "NameType"));
                    altNames.add(v(n, "FullText") + (type.isEmpty() ? "" : " (" + type + ")"));
                }
            }
            for (RecordLine role : idx.of("EventRole")) {
                if (!guid.toString().equals(v(role, "Person"))) {
                    continue;
                }
                RecordLine ev = idx.get(v(role, "Event"));
                if (ev != null) {
                    events.add(describeEvent(ev, role, idx, labels));
                }
            }
            for (RecordLine d : idx.of("Document")) {
                if (guid.toString().equals(v(d, "SubjectGuid"))) {
                    docs.add(new DocBlock(nz(v(d, "Title")), nz(v(d, "Text"))));
                }
            }
            Set<String> subjects = new HashSet<>();
            subjects.add(guid.toString());
            facts.forEach(f -> subjects.add(f.guid()));
            Set<String> seen = new LinkedHashSet<>();
            for (RecordLine r : idx.of("SourceReference")) {
                if (!subjects.contains(v(r, "SubjectGuid"))) {
                    continue;
                }
                RecordLine src = idx.get(v(r, "Source"));
                if (src != null) {
                    String text = nz(v(src, "Title")) + (v(r, "Page") == null ? "" : ", " + v(r, "Page"));
                    if (seen.add(text)) {
                        sources.add(text);
                    }
                }
            }
        }

        List<Relative> relatives = new ArrayList<>();
        Set<String> done = new HashSet<>();
        for (Edge e : edges) {
            String type = e.relType();
            UUID other = e.person1().equals(guid) ? e.person2() : e.person1();
            String label;
            if ("parentchild".equals(type)) {
                boolean otherIsParent = e.person2().equals(guid);
                String gender = personSet.contains(other) ? v(personLine.get(other), "Gender") : null;
                label = otherIsParent ? ("Male".equalsIgnoreCase(gender) ? "Отец" : "Female".equalsIgnoreCase(gender) ? "Мать" : "Родитель")
                        : ("Male".equalsIgnoreCase(gender) ? "Сын" : "Female".equalsIgnoreCase(gender) ? "Дочь" : "Ребёнок");
            } else if ("couple".equals(type)) {
                label = "Партнёр";
            } else {
                continue;
            }
            if (!done.add(label + other)) {
                continue;
            }
            if (personSet.contains(other)) {
                RecordLine ol = personLine.get(other);
                String y = years(null, idx);
                relatives.add(new Relative(label, name(ol), other));
            } else if (outsideNames.containsKey(other)) {
                relatives.add(new Relative(label, outsideNames.get(other), null));
            }
        }
        relatives.sort(Comparator.comparingInt((Relative r) -> relOrder(r.label())).thenComparing(Relative::text));

        return new Card(guid, name(p), String.join(", ", numbers), years(facts, idx), labels.label("Gender", v(p, "Gender")),
                full ? nz(v(p, "Summary")) : "", full ? nz(v(p, "Biography")) : "", altNames, factLines, events,
                relatives, docs, sources, photoKey);
    }

    private static int relOrder(String label) {
        return switch (label) {
            case "Отец", "Мать", "Родитель" -> 0;
            case "Партнёр" -> 1;
            default -> 2;
        };
    }

    private String describeFact(RecordLine f, Index idx, Labels labels) {
        StringBuilder sb = new StringBuilder(labels.label("FactType", v(f, "FactType")));
        String when = when(f);
        if (!when.isEmpty()) {
            sb.append(": ").append(when);
        }
        String place = placeOf(f, idx);
        if (!place.isEmpty()) {
            sb.append(when.isEmpty() ? ": " : ", ").append(place);
        }
        if (v(f, "Value") != null) {
            sb.append(" - ").append(v(f, "Value"));
        }
        if (v(f, "Description") != null) {
            sb.append(". ").append(v(f, "Description"));
        }
        return sb.toString();
    }

    private String describeEvent(RecordLine ev, RecordLine role, Index idx, Labels labels) {
        StringBuilder sb = new StringBuilder(v(ev, "Title") != null ? v(ev, "Title") : labels.label("EventType", v(ev, "EventType")));
        String when = when(ev);
        if (!when.isEmpty()) {
            sb.append(", ").append(when);
        }
        String place = placeOf(ev, idx);
        if (!place.isEmpty()) {
            sb.append(", ").append(place);
        }
        String r = labels.label("EventRoleType", v(role, "Role"));
        if (!r.isEmpty() && !"Principal".equals(v(role, "Role"))) {
            sb.append(" (").append(r).append(")");
        }
        return sb.toString();
    }

    private static String when(RecordLine r) {
        if (v(r, "DateText") != null) {
            return v(r, "DateText");
        }
        String d = v(r, "Date");
        if (d == null) {
            return "";
        }
        try {
            return LocalDate.parse(d.substring(0, Math.min(10, d.length()))).format(RU_DATE);
        } catch (RuntimeException e) {
            return d;
        }
    }

    private String placeOf(RecordLine r, Index idx) {
        if (r == null) {
            return "";
        }
        if (v(r, "PlaceText") != null) {
            return v(r, "PlaceText");
        }
        RecordLine place = idx.get(v(r, "Place"));
        List<String> chain = new ArrayList<>();
        for (int i = 0; place != null && i < 4; i++) {
            chain.add(nz(v(place, "Name")));
            place = idx.get(v(place, "Parent"));
        }
        return String.join(", ", chain);
    }

    private RecordLine first(List<RecordLine> facts, String type) {
        if (facts == null) {
            return null;
        }
        return facts.stream().filter(f -> type.equals(v(f, "FactType")))
                .min(Comparator.comparing(f -> nz(v(f, "Date")))).orElse(null);
    }

    private String years(List<RecordLine> facts, Index idx) {
        String b = year(first(facts, "Birth"));
        String d = year(first(facts, "Death"));
        if (b.isEmpty() && d.isEmpty()) {
            return "";
        }
        if (!b.isEmpty() && !d.isEmpty()) {
            return b + "-" + d;
        }
        return b.isEmpty() ? "ум. " + d : "р. " + b;
    }

    private static String year(RecordLine f) {
        if (f == null) {
            return "";
        }
        for (String field : new String[]{"Date", "DateText"}) {
            if (v(f, field) != null) {
                Matcher m = YEAR.matcher(v(f, field));
                if (m.find()) {
                    return m.group(1);
                }
            }
        }
        return "";
    }

    private String sortKey(List<RecordLine> facts, Index idx) {
        String y = year(first(facts, "Birth"));
        return y.isEmpty() ? "9999" : y;
    }

    private static String plural(int n, String one, String few, String many) {
        int m100 = n % 100;
        int m10 = n % 10;
        if (m100 >= 11 && m100 <= 14) {
            return many;
        }
        return m10 == 1 ? one : m10 >= 2 && m10 <= 4 ? few : many;
    }

    private static String name(RecordLine p) {
        return p == null || p.name() == null ? "" : p.name();
    }

    private static String v(RecordLine r, String field) {
        if (r == null || r.values() == null) {
            return null;
        }
        String s = r.values().get(field);
        return s == null || s.isBlank() ? null : s;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static UUID uuid(String s) {
        try {
            return s == null ? null : UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static final class Index {

        private final Map<String, RecordLine> byGuid = new HashMap<>();
        private final Map<String, List<RecordLine>> byObject = new HashMap<>();

        Index(List<RecordLine> lines) {
            for (RecordLine l : lines) {
                byGuid.put(l.guid(), l);
                byObject.computeIfAbsent(l.object(), k -> new ArrayList<>()).add(l);
            }
        }

        List<RecordLine> of(String object) {
            return byObject.getOrDefault(object, List.of());
        }

        RecordLine get(String guid) {
            return guid == null ? null : byGuid.get(guid);
        }
    }

    /** Русские подписи значений списков; при их отсутствии используется системное имя. */
    private final class Labels {

        private final Map<String, Map<String, String>> byset = new LinkedHashMap<>();

        Labels(int orgId) {
            for (String set : LABELLED_SETS) {
                Map<String, String> m = new HashMap<>();
                Integer gvs = schema.findGvs(orgId, set).orElse(null);
                if (gvs != null) {
                    for (PickValue pv : schema.values(gvs, null)) {
                        String ru = pv.labels() == null ? null : pv.labels().get("ru");
                        m.put(pv.apiName(), ru == null || ru.isBlank() ? pv.apiName() : ru);
                    }
                }
                byset.put(set, m);
            }
        }

        String label(String set, String value) {
            if (value == null) {
                return "";
            }
            return byset.getOrDefault(set, Map.of()).getOrDefault(value, value);
        }
    }
}
