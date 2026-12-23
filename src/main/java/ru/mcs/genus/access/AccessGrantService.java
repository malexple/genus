package ru.mcs.genus.access;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class AccessGrantService {

    private final AccessGrantRepository grants;
    private final VisibilityService visibility;

    public AccessGrantService(AccessGrantRepository grants, VisibilityService visibility) {
        this.grants = grants;
        this.visibility = visibility;
    }

    @Transactional
    public AccessGrant request(int orgId, UUID granteeUserId, UUID rootPersonGuid, GrantScope scope,
                               UUID addressedUserId, String reason, OffsetDateTime expiresAt) {
        if (granteeUserId.equals(addressedUserId)) {
            throw new AccessException("Cannot address a request to yourself");
        }
        if (!visibility.canSeeFully(orgId, addressedUserId, rootPersonGuid)) {
            throw new AccessException("Addressed user does not see the requested branch");
        }
        return grants.insert(orgId, granteeUserId, rootPersonGuid, scope, addressedUserId, reason, expiresAt);
    }

    @Transactional
    public AccessGrant decide(int orgId, UUID grantId, UUID byUserId, boolean approve) {
        AccessGrant g = load(orgId, grantId);
        if (!g.addressedUserId().equals(byUserId)) {
            throw new AccessException("Only the addressed user can decide");
        }
        if (g.status() != GrantStatus.PENDING) {
            throw new AccessException("Grant is not pending: " + g.status());
        }
        grants.setStatus(orgId, grantId, approve ? GrantStatus.APPROVED : GrantStatus.DENIED, byUserId);
        return load(orgId, grantId);
    }

    @Transactional
    public AccessGrant revoke(int orgId, UUID grantId, UUID byUserId) {
        AccessGrant g = load(orgId, grantId);
        if (!g.addressedUserId().equals(byUserId) && !g.granteeUserId().equals(byUserId)) {
            throw new AccessException("Only the addressed user or the grantee can revoke");
        }
        grants.setStatus(orgId, grantId, GrantStatus.REVOKED, byUserId);
        return load(orgId, grantId);
    }

    @Transactional(readOnly = true)
    public List<AccessGrant> pendingFor(int orgId, UUID addressedUserId) {
        return grants.pendingFor(orgId, addressedUserId);
    }

    private AccessGrant load(int orgId, UUID grantId) {
        return grants.find(orgId, grantId).orElseThrow(() -> new AccessException("Grant not found: " + grantId));
    }
}
