package ru.mcs.genus.security;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import ru.mcs.genus.config.GenusProperties;

@Service
public class GenusUserDetailsService implements UserDetailsService {

    private final AppUserRepository users;
    private final GenusProperties props;

    public GenusUserDetailsService(AppUserRepository users, GenusProperties props) {
        this.users = users;
        this.props = props;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        return users.findByEmail(props.defaultOrgId(), username)
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
    }
}
