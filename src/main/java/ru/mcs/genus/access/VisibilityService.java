package ru.mcs.genus.access;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Видимость рода. Пользователь U видит полностью всех потомков (по кровным связям) каждого из своих
 * кровных предков, включая самого себя. Это даёт братьев, двоюродных и дальше по общему предку, а родню
 * двоюродного брата по его матери не показывает, пока не найдётся общий предок. Плюс одобренные гранты
 * и персоны, которые пользователь сам внёс (они и их потомки). Ограниченный доступ (только для
 * отображения): второй кровный родитель видимого человека и партнёры.
 */
@Service
public class VisibilityService {

    private static final UUID NIL = new UUID(0L, 0L);

    private final VisibilityRepository visibility;
    private final UserLookupRepository users;
    private final AccessGrantRepository grants;

    public VisibilityService(VisibilityRepository visibility, UserLookupRepository users,
                             AccessGrantRepository grants) {
        this.visibility = visibility;
        this.users = users;
        this.grants = grants;
    }

    @Transactional(readOnly = true)
    public Map<UUID, AccessLevel> visibility(int orgId, UUID userId) {
        List<UUID> kin = new ArrayList<>();
        List<UUID> sub = new ArrayList<>(users.authoredPersons(orgId, userId));
        users.personGuid(orgId, userId).ifPresent(kin::add);
        for (AccessGrant g : grants.activeFor(orgId, userId)) {
            (g.scope() == GrantScope.KIN ? kin : sub).add(g.rootPersonGuid());
        }
        if (kin.isEmpty()) {
            kin.add(NIL);
        }
        if (sub.isEmpty()) {
            sub.add(NIL);
        }
        Map<UUID, AccessLevel> result = new HashMap<>();
        for (Map.Entry<UUID, AccessLevel> e : visibility.compute(orgId, kin, sub)) {
            result.merge(e.getKey(), e.getValue(), (a, b) -> a.ordinal() <= b.ordinal() ? a : b);
        }
        return result;
    }

    @Transactional(readOnly = true)
    public boolean canSeeFully(int orgId, UUID userId, UUID personGuid) {
        return visibility(orgId, userId).get(personGuid) == AccessLevel.FULL;
    }
}
