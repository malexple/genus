package ru.mcs.genus.web;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import ru.mcs.genus.access.AccessException;
import ru.mcs.genus.access.VisibilityService;
import ru.mcs.genus.config.GenusProperties;
import ru.mcs.genus.security.AppUserRepository;
import ru.mcs.genus.security.GenusUserDetails;
import ru.mcs.genus.security.InvitationService;
import ru.mcs.genus.security.TreeRepository;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;

@RestController
@RequestMapping("/api/trees/{treeId}")
public class InvitationApiController {

    public record InviteRequest(String role, UUID personGuid, Integer maxUses, Integer ttlHours) {
    }

    public record InviteResponse(String url, OffsetDateTime expiresAt) {
    }

    public record LinkPersonRequest(UUID personGuid) {
    }

    private final InvitationService invitations;
    private final TreeRepository trees;
    private final AppUserRepository users;
    private final VisibilityService visibility;
    private final GenusProperties props;

    public InvitationApiController(InvitationService invitations, TreeRepository trees, AppUserRepository users,
                                   VisibilityService visibility, GenusProperties props) {
        this.invitations = invitations;
        this.trees = trees;
        this.users = users;
        this.visibility = visibility;
        this.props = props;
    }

    @PostMapping("/invitations")
    public InviteResponse invite(@PathVariable int treeId, @RequestBody InviteRequest req,
                                 @AuthenticationPrincipal GenusUserDetails me) {
        var created = invitations.create(props.defaultOrgId(), treeId, me.userId(),
                req.role() == null ? "VIEWER" : req.role(), req.personGuid(),
                req.maxUses() == null ? 1 : req.maxUses(),
                Duration.ofHours(req.ttlHours() == null ? 72 : req.ttlHours()));
        String url = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/invite/{t}").buildAndExpand(created.token()).toUriString();
        return new InviteResponse(url, created.expiresAt());
    }

    /** Привязка участника к Person определяет его видимость рода, поэтому доступна только владельцу архива. */
    @PostMapping("/members/{userId}/person")
    public void linkPerson(@PathVariable int treeId, @PathVariable UUID userId, @RequestBody LinkPersonRequest req,
                           @AuthenticationPrincipal GenusUserDetails me) {
        int orgId = props.defaultOrgId();
        if (!"OWNER".equals(trees.memberRole(treeId, me.userId()).orElse(null))) {
            throw new AccessException("Only the tree owner can link people");
        }
        if (trees.memberRole(treeId, userId).isEmpty()) {
            throw new AccessException("User is not a member of this tree");
        }
        if (req.personGuid() == null || !visibility.canSeeFully(orgId, me.userId(), req.personGuid())) {
            throw new AccessException("You cannot link a person you do not see");
        }
        users.setPersonGuid(orgId, userId, req.personGuid());
    }
}
