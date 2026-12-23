package ru.mcs.genus.access;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mcs.genus.pivot.model.MtField;
import ru.mcs.genus.pivot.model.MtRecord;
import ru.mcs.genus.pivot.repo.MetadataRepository;
import ru.mcs.genus.pivot.repo.RecordRepository;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Видимость произвольной записи через персоны-якоря.
 * Person: любой уровень доступа. Name, Fact, EventRole: якорь Person виден полностью.
 * Relationship: оба конца видны и хотя бы один полностью. Event: виден, если виден участник (EventRole).
 * Document и SourceReference: виден субъект (SubjectGuid) -- персона полностью либо запись, которая сама видна.
 * SourceDescription: виден, если виден любой документ или ссылка на него.
 * Agent: по PersonRef, если он задан. PlaceDescription: общий справочник.
 * Создатель всегда видит свои источники, ссылки и документы. Прочие объекты: только создатель.
 */
@Service
public class RecordVisibilityService {

    private static final int MAX_DEPTH = 4;

    private final VisibilityService visibility;
    private final RecordRepository records;
    private final MetadataRepository meta;
    private final RecordLinkRepository links;

    public RecordVisibilityService(VisibilityService visibility, RecordRepository records,
                                   MetadataRepository meta, RecordLinkRepository links) {
        this.visibility = visibility;
        this.records = records;
        this.meta = meta;
        this.links = links;
    }

    @Transactional(readOnly = true)
    public ReadContext open(int orgId, UUID userId) {
        return new ReadContext(orgId, userId, visibility.visibility(orgId, userId), links.objectNames(orgId));
    }

    public final class ReadContext {

        private final int orgId;
        private final UUID userId;
        private final Map<UUID, AccessLevel> levels;
        private final Map<Integer, String> objectNames;
        private final Map<Integer, Map<String, Integer>> slots = new HashMap<>();
        private final Map<UUID, Boolean> memo = new HashMap<>();

        private ReadContext(int orgId, UUID userId, Map<UUID, AccessLevel> levels, Map<Integer, String> objectNames) {
            this.orgId = orgId;
            this.userId = userId;
            this.levels = levels;
            this.objectNames = objectNames;
        }

        public AccessLevel levelOf(UUID personGuid) {
            return levels.get(personGuid);
        }

        public String objectName(int objId) {
            return objectNames.getOrDefault(objId, "");
        }

        public boolean canRead(UUID guid) {
            return check(guid, 0, new HashSet<>());
        }

        private boolean check(UUID guid, int depth, Set<UUID> path) {
            Boolean known = memo.get(guid);
            if (known != null) {
                return known;
            }
            if (depth > MAX_DEPTH || !path.add(guid)) {
                return false;
            }
            MtRecord rec = records.find(orgId, guid).orElse(null);
            boolean result = rec != null && evaluate(rec, depth, path);
            path.remove(guid);
            memo.put(guid, result);
            return result;
        }

        private boolean evaluate(MtRecord rec, int depth, Set<UUID> path) {
            UUID guid = rec.getGuid();
            return switch (objectName(rec.getObjId())) {
                case "Person" -> levels.containsKey(guid);
                case "Name", "Fact", "EventRole" -> isFull(ref(rec, "Person"));
                case "Relationship" -> relationship(rec);
                case "Event" -> anyReadable(links.findReferencing(orgId, "EventRole", "Event", guid), depth, path);
                case "SourceReference", "Document" -> createdByMe(guid) || subjectReadable(rec, depth, path);
                case "SourceDescription" -> createdByMe(guid)
                        || anyReadable(links.findReferencing(orgId, "SourceReference", "Source", guid), depth, path)
                        || anyReadable(links.findReferencing(orgId, "Document", "Source", guid), depth, path);
                case "Agent" -> {
                    UUID person = ref(rec, "PersonRef");
                    yield person == null || isFull(person);
                }
                case "PlaceDescription" -> true;
                default -> createdByMe(guid);
            };
        }

        private boolean relationship(MtRecord rec) {
            UUID p1 = ref(rec, "Person1");
            UUID p2 = ref(rec, "Person2");
            if (p1 == null || p2 == null || !levels.containsKey(p1) || !levels.containsKey(p2)) {
                return false;
            }
            return levels.get(p1) == AccessLevel.FULL || levels.get(p2) == AccessLevel.FULL;
        }

        private boolean subjectReadable(MtRecord rec, int depth, Set<UUID> path) {
            UUID subject = ref(rec, "SubjectGuid");
            if (subject == null) {
                return false;
            }
            AccessLevel level = levels.get(subject);
            return level != null ? level == AccessLevel.FULL : check(subject, depth + 1, path);
        }

        private boolean anyReadable(List<UUID> guids, int depth, Set<UUID> path) {
            for (UUID g : guids) {
                if (check(g, depth + 1, path)) {
                    return true;
                }
            }
            return false;
        }

        private boolean isFull(UUID personGuid) {
            return personGuid != null && levels.get(personGuid) == AccessLevel.FULL;
        }

        private boolean createdByMe(UUID guid) {
            return links.createdBy(orgId, guid).filter(userId::equals).isPresent();
        }

        private UUID ref(MtRecord rec, String fieldName) {
            Integer slot = slots.computeIfAbsent(rec.getObjId(), id -> {
                Map<String, Integer> m = new HashMap<>();
                for (MtField f : meta.fieldsOf(orgId, id)) {
                    m.put(f.fieldName(), f.fieldNum());
                }
                return m;
            }).get(fieldName);
            if (slot == null || rec.getValue(slot) == null) {
                return null;
            }
            try {
                return UUID.fromString(rec.getValue(slot));
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }
}
