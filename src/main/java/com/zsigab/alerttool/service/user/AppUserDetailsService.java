package com.zsigab.alerttool.service.user;

import com.zsigab.alerttool.model.AppUser;
import com.zsigab.alerttool.model.AuthProvider;
import com.zsigab.alerttool.repository.AppUserRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/**
 * Loads a user for the local login. A user of an external provider has no password, so this
 * service reports it as "not found". The error is the same as for an unknown email.
 */
@Service
public class AppUserDetailsService implements UserDetailsService {

    private final AppUserRepository users;

    public AppUserDetailsService(AppUserRepository users) {
        this.users = users;
    }

    @Override
    public UserDetails loadUserByUsername(String email) {
        AppUser user = users.findByEmail(AppUser.normalizeEmail(email))
            .filter(u -> u.getAuthProvider() == AuthProvider.LOCAL && u.getPasswordHash() != null)
            .orElseThrow(() -> new UsernameNotFoundException("Unknown user."));
        return new AppUserDetails(user);
    }
}
