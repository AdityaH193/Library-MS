package com.library.service;

import com.library.dto.AuthResponse;
import com.library.dto.LoginRequest;
import com.library.dto.RegisterRequest;
import com.library.dto.UserResponse;
import com.library.entity.Role;
import com.library.entity.User;
import com.library.entity.enums.RoleName;
import com.library.exception.DuplicateResourceException;
import com.library.exception.InvalidCredentialsException;
import com.library.exception.ResourceNotFoundException;
import com.library.repository.RoleRepository;
import com.library.repository.UserRepository;
import com.library.security.JwtService;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Registration and login.
 *
 * <p>Implements the authentication half of Phase 2:
 * <pre>
 *   register -> validate -> BCrypt hash -> save
 *   login    -> verify credentials -> sign JWT -> return token
 * </pre>
 */
@Service
@Transactional(readOnly = true)
public class AuthService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    public AuthService(UserRepository userRepository,
                       RoleRepository roleRepository,
                       PasswordEncoder passwordEncoder,
                       AuthenticationManager authenticationManager,
                       JwtService jwtService) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
    }

    /**
     * Registers a new MEMBER.
     *
     * <p>The role is fixed here, never taken from the request. A public endpoint
     * that accepted a role would let anyone register as ADMIN.
     *
     * <p>Returns the created user rather than a token: registering and signing in
     * are separate acts, and keeping them apart means a future email-verification
     * step can be inserted between them without changing the login contract.
     *
     * @throws DuplicateResourceException if the email is already registered
     */
    @Transactional
    public UserResponse register(RegisterRequest request) {
        String email = normaliseEmail(request.email());

        if (userRepository.existsByEmail(email)) {
            throw new DuplicateResourceException("User", "email", email);
        }

        /*
         * The ONLY place a raw password is touched. It is hashed immediately and
         * the plaintext is never stored, logged, or returned.
         */
        User user = new User(
                request.firstName().trim(),
                request.lastName().trim(),
                email,
                passwordEncoder.encode(request.password())
        );
        user.setPhone(emptyToNull(request.phone()));

        Role memberRole = roleRepository.findByName(RoleName.MEMBER)
                .orElseThrow(() -> new ResourceNotFoundException("Role", RoleName.MEMBER));
        user.addRole(memberRole);

        return toResponse(userRepository.save(user));
    }

    /**
     * Verifies credentials and issues a JWT.
     *
     * <p>Delegates the actual check to Spring Security's
     * {@link AuthenticationManager}, which loads the user via
     * {@code CustomUserDetailsService}, compares the submitted password against
     * the stored BCrypt hash, and applies the account-status rules. Comparing
     * hashes by hand here would risk a non-constant-time comparison and would
     * duplicate logic the framework already gets right.
     *
     * @throws InvalidCredentialsException for every failure mode, deliberately
     *         indistinguishable from the outside
     */
    public AuthResponse login(LoginRequest request) {
        String email = normaliseEmail(request.email());

        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(email, request.password()));
        } catch (AuthenticationException ex) {
            // Bad password, unknown email, suspended account - all one response.
            throw new InvalidCredentialsException();
        }

        // Authentication succeeded, so the row is guaranteed to exist.
        User user = userRepository.findByEmail(email)
                .orElseThrow(InvalidCredentialsException::new);

        List<String> roles = user.getRoles().stream()
                .map(role -> role.getName().name())
                .toList();

        String token = jwtService.generateToken(user.getId(), user.getEmail(), roles);

        return new AuthResponse(token, jwtService.getExpirationSeconds(), toResponse(user));
    }

    /**
     * Emails are compared case-insensitively.
     *
     * <p>Without this, "Anusha@example.com" and "anusha@example.com" would be two
     * accounts, and the UNIQUE constraint would not stop it. Normalising on the
     * way in makes the constraint mean what it is meant to mean.
     */
    private static String normaliseEmail(String email) {
        return email == null ? null : email.trim().toLowerCase();
    }

    /** Stores an omitted optional field as NULL rather than an empty string. */
    private static String emptyToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    /**
     * Entity to safe response DTO.
     *
     * <p>Shared with {@code UserService}, hence package-visible and static: the
     * password-omitting mapping must exist in exactly one place, or a second copy
     * will eventually forget to omit it.
     */
    static UserResponse toResponse(User user) {
        return new UserResponse(
                user.getId(),
                user.getFirstName(),
                user.getLastName(),
                user.getEmail(),
                user.getPhone(),
                user.getMembershipDate(),
                user.getStatus().name(),
                user.getRoles().stream().map(role -> role.getName().name()).sorted().toList()
        );
    }
}
