package ru.mcs.genus.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationProvider authenticationProvider(GenusUserDetailsService users, PasswordEncoder encoder) {
        TotpDaoAuthenticationProvider provider = new TotpDaoAuthenticationProvider();
        provider.setUserDetailsService(users);
        provider.setPasswordEncoder(encoder);
        return provider;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, AuthenticationProvider provider,
                                           AdminAuthorizationManager adminOnly) throws Exception {
        http.authenticationProvider(provider)
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/login", "/invite/**", "/error", "/actuator/health",
                                "/css/**", "/js/**", "/images/**", "/fonts/**").permitAll()
                        .requestMatchers("/setup/**", "/api/schema/**").access(adminOnly)
                        .anyRequest().authenticated())
                .formLogin(f -> f
                        .loginPage("/login")
                        .authenticationDetailsSource(TotpAuthDetails::new)
                        .defaultSuccessUrl("/", true)
                        .permitAll())
                .logout(l -> l.logoutSuccessUrl("/login?logout"))
                .headers(h -> h.contentSecurityPolicy(c -> c.policyDirectives(
                        "default-src 'self'; style-src 'self' 'unsafe-inline'; frame-ancestors 'none'")));
        return http.build();
    }
}
