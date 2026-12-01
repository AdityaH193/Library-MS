package com.library.security;

import com.library.repository.UserRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Loads a user for Spring Security during LOGIN.
 *
 * <p>Used only by the authentication manager when verifying an email and
 * password. Requests carrying a JWT do not come through here - their principal
 * is rebuilt from the token's claims, which is what makes those requests
 * stateless and free of a per-request user query.
 */
@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    public CustomUserDetailsService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /**
     * @param email the login identifier (Spring calls it "username")
     * @throws UsernameNotFoundException deliberately, with a generic message:
     *         distinguishing "no such account" from "wrong password" would let
     *         an attacker enumerate which email addresses are registered
     */
    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String email) {
        return userRepository.findByEmail(email)
                .map(UserPrincipal::new)
                .orElseThrow(() -> new UsernameNotFoundException("Invalid email or password"));
    }
}
