package ru.mcs.genus.security;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.mcs.genus.access.AccessException;
import ru.mcs.genus.access.VisibilityService;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class InvitationService {

    public record CreatedInvitation(String token, OffsetDateTime expiresAt) {
    }

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Set<String> ROLES = Set.of("EDITOR", "VIEWER");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final InvitationRepository invitations;
    private final TreeRepository trees;
    private final AppUserRepository users;
    private final VisibilityService visibility;
    private final PasswordEncoder encoder;

    public InvitationService(InvitationRepository invitations, TreeRepository trees, AppUserRepository users,
                             VisibilityService visibility, PasswordEncoder encoder) {
        this.invitations = invitations;
        this.trees = trees;
        this.users = users;
        this.visibility = visibility;
        this.encoder = encoder;
    }

    @Transactional
    public CreatedInvitation create(int orgId, int treeId, UUID byUser, String role, UUID personGuid,
                                    int maxUses, Duration ttl) {
        if (!"OWNER".equals(trees.memberRole(treeId, byUser).orElse(null))) {
            throw new AccessException("Only the tree owner can invite");
        }
        if (!ROLES.contains(role)) {
            throw new AccessException("Role must be EDITOR or VIEWER");
        }
        if (maxUses < 1 || maxUses > 1000 || ttl.isNegative() || ttl.isZero() || ttl.compareTo(Duration.ofDays(30)) > 0) {
            throw new AccessException("maxUses must be 1..1000 and ttl up to 30 days");
        }
        if (personGuid != null && !visibility.canSeeFully(orgId, byUser, personGuid)) {
            throw new AccessException("You cannot link a person you do not see");
        }
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        OffsetDateTime expires = OffsetDateTime.now().plus(ttl);
        invitations.insert(treeId, hash(token), role, personGuid, maxUses, expires, byUser);
        return new CreatedInvitation(token, expires);
    }

    @Transactional(readOnly = true)
    public Optional<InvitationInfo> peek(String token) {
        return invitations.peek(hash(token));
    }

    @Transactional
    public UUID register(int orgId, String token, String email, String displayName, String rawPassword) {
        if (email == null || !EMAIL.matcher(email.strip()).matches()) {
            throw new AccessException("Invalid email");
        }
        if (rawPassword == null || rawPassword.length() < 10 || rawPassword.length() > 72) {
            throw new AccessException("Password must be 10..72 characters");
        }
        String normalized = email.strip();
        if (users.findByEmail(orgId, normalized).isPresent()) {
            throw new AccessException("Email is already registered; log in and use the invitation link");
        }
        InvitationInfo inv = invitations.consume(hash(token))
                .orElseThrow(() -> new AccessException("Invitation is invalid, expired or used up"));
        UUID userId = users.insert(orgId, normalized, displayName, encoder.encode(rawPassword));
        trees.addMember(inv.treeId(), userId, inv.role());
        if (inv.personGuid() != null) {
            users.setPersonGuid(orgId, userId, inv.personGuid());
        }
        return userId;
    }

    @Transactional
    public void join(int orgId, String token, UUID userId) {
        InvitationInfo inv = invitations.consume(hash(token))
                .orElseThrow(() -> new AccessException("Invitation is invalid, expired or used up"));
        trees.addMember(inv.treeId(), userId, inv.role());
        GenusUserDetails u = users.findById(orgId, userId)
                .orElseThrow(() -> new AccessException("User not found"));
        if (inv.personGuid() != null && u.personGuid() == null) {
            users.setPersonGuid(orgId, userId, inv.personGuid());
        }
    }

    static String hash(String token) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
