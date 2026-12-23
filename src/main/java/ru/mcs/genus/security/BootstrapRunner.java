package ru.mcs.genus.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import ru.mcs.genus.config.GenusProperties;

@Component
public class BootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BootstrapRunner.class);

    private final BootstrapService bootstrap;
    private final GenusProperties props;
    private final String email;
    private final String password;

    public BootstrapRunner(BootstrapService bootstrap, GenusProperties props,
                           @Value("${genus.bootstrap.admin-email:}") String email,
                           @Value("${genus.bootstrap.admin-password:}") String password) {
        this.bootstrap = bootstrap;
        this.props = props;
        this.email = email;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email.isBlank() || password.isBlank()) {
            return;
        }
        if (bootstrap.ensureAdmin(props.defaultOrgId(), email, password)) {
            log.info("Bootstrap admin created: {}", email);
        }
    }
}
