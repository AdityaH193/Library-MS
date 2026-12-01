package com.library.security;

import com.library.entity.User;
import com.library.entity.enums.UserStatus;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

/**
 * Adapts the {@link User} entity to Spring Security's {@link UserDetails}.
 *
 * <p>An adapter rather than making the entity implement UserDetails directly.
 * That would drag Spring Security's contract (and methods like
 * {@code isAccountNonLocked}) into the persistence model, coupling the domain to
 * the framework for no gain.
 *
 * <p>The entity's ID is exposed so services can resolve "the current user"
 * without a second query by email.
 */
public class UserPrincipal implements UserDetails {

    /**
     * Spring Security's convention: {@code hasRole("ADMIN")} tests for the
     * authority string "ROLE_ADMIN". Storing the enum name unprefixed in the
     * database and adding the prefix here keeps that framework detail out of the
     * schema.
     */
    private static final String ROLE_PREFIX = "ROLE_";

    private final Long id;
    private final String email;
    private final String passwordHash;
    private final UserStatus status;
    private final List<GrantedAuthority> authorities;

    public UserPrincipal(User user) {
        this.id = user.getId();
        this.email = user.getEmail();
        this.passwordHash = user.getPassword();
        this.status = user.getStatus();
        this.authorities = user.getRoles()
                .stream()
                .map(role -> (GrantedAuthority) new SimpleGrantedAuthority(
                        ROLE_PREFIX + role.getName().name()))
                .toList();
    }

    /** Rebuilds a principal from token claims, with no database round trip. */
    public UserPrincipal(Long id, String email, List<String> roleNames) {
        this.id = id;
        this.email = email;
        this.passwordHash = null;
        this.status = UserStatus.ACTIVE;
        this.authorities = roleNames.stream()
                .map(name -> (GrantedAuthority) new SimpleGrantedAuthority(ROLE_PREFIX + name))
                .toList();
    }

    public Long getId() {
        return id;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    /** Spring Security's "username" is this system's email. */
    @Override
    public String getUsername() {
        return email;
    }

    /**
     * A SUSPENDED member cannot authenticate at all.
     *
     * <p>Enforced here rather than in each service so that suspension blocks
     * login itself, instead of being re-checked at every endpoint and missed
     * at one of them.
     */
    @Override
    public boolean isEnabled() {
        return status == UserStatus.ACTIVE;
    }

    @Override
    public boolean isAccountNonExpired() {
        return status != UserStatus.EXPIRED;
    }

    @Override
    public boolean isAccountNonLocked() {
        return status != UserStatus.SUSPENDED;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }
}
