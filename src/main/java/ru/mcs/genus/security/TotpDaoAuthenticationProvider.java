package ru.mcs.genus.security;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.Instant;

/** Проверяет пароль, а если пользователь включил 2FA, то и код TOTP из параметра формы totp. */
public class TotpDaoAuthenticationProvider extends DaoAuthenticationProvider {

    @Override
    protected void additionalAuthenticationChecks(UserDetails userDetails,
                                                  UsernamePasswordAuthenticationToken authentication)
            throws AuthenticationException {
        super.additionalAuthenticationChecks(userDetails, authentication);
        if (userDetails instanceof GenusUserDetails u && u.totpEnabled()) {
            String code = authentication.getDetails() instanceof TotpAuthDetails d ? d.totp() : null;
            if (!Totp.verify(u.totpSecret(), code, Instant.now())) {
                throw new BadCredentialsException("Invalid two-factor code");
            }
        }
    }
}
