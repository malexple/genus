package ru.mcs.genus.web;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.mcs.genus.access.AccessException;
import ru.mcs.genus.config.GenusProperties;
import ru.mcs.genus.security.AppUserRepository;
import ru.mcs.genus.security.GenusUserDetails;
import ru.mcs.genus.security.Totp;

import java.time.Instant;

@RestController
@RequestMapping("/api/account/totp")
public class TotpApiController {

    public record SetupResponse(String secret, String otpauthUri) {
    }

    public record CodeRequest(String code) {
    }

    private final AppUserRepository users;
    private final GenusProperties props;

    public TotpApiController(AppUserRepository users, GenusProperties props) {
        this.users = users;
        this.props = props;
    }

    @PostMapping("/setup")
    public SetupResponse setup(@AuthenticationPrincipal GenusUserDetails me) {
        GenusUserDetails fresh = fresh(me);
        if (fresh.totpEnabled()) {
            throw new AccessException("Two-factor authentication is already enabled");
        }
        String secret = Totp.newSecret();
        users.setTotpSecret(me.userId(), secret);
        return new SetupResponse(secret, Totp.otpauthUri("Genus", fresh.email(), secret));
    }

    @PostMapping("/confirm")
    public void confirm(@RequestBody CodeRequest req, @AuthenticationPrincipal GenusUserDetails me) {
        GenusUserDetails fresh = fresh(me);
        if (fresh.totpSecret() == null || !Totp.verify(fresh.totpSecret(), req.code(), Instant.now())) {
            throw new AccessException("Invalid code");
        }
        users.setTotpEnabled(me.userId(), true);
    }

    @PostMapping("/disable")
    public void disable(@RequestBody CodeRequest req, @AuthenticationPrincipal GenusUserDetails me) {
        GenusUserDetails fresh = fresh(me);
        if (!fresh.totpEnabled() || !Totp.verify(fresh.totpSecret(), req.code(), Instant.now())) {
            throw new AccessException("Invalid code");
        }
        users.setTotpEnabled(me.userId(), false);
    }

    private GenusUserDetails fresh(GenusUserDetails me) {
        return users.findById(props.defaultOrgId(), me.userId())
                .orElseThrow(() -> new AccessException("User not found"));
    }
}
