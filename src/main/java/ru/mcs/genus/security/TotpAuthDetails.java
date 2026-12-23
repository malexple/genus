package ru.mcs.genus.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.web.authentication.WebAuthenticationDetails;

public class TotpAuthDetails extends WebAuthenticationDetails {

    private final String totp;

    public TotpAuthDetails(HttpServletRequest request) {
        super(request);
        this.totp = request.getParameter("totp");
    }

    public String totp() {
        return totp;
    }
}
