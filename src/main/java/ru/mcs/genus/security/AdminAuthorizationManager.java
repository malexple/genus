package ru.mcs.genus.security;

import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.stereotype.Component;
import ru.mcs.genus.schema.AdminRepository;

import java.util.function.Supplier;

/** Доступ к /setup/** и /api/schema/** только администратору; флаг читается из БД на каждый запрос. */
@Component
public class AdminAuthorizationManager implements AuthorizationManager<RequestAuthorizationContext> {

    private final AdminRepository admins;

    public AdminAuthorizationManager(AdminRepository admins) {
        this.admins = admins;
    }

    @Override
    public AuthorizationDecision check(Supplier<Authentication> authentication, RequestAuthorizationContext context) {
        Authentication auth = authentication.get();
        boolean granted = auth != null && auth.isAuthenticated()
                && auth.getPrincipal() instanceof GenusUserDetails u && admins.isAdmin(u.userId());
        return new AuthorizationDecision(granted);
    }
}
