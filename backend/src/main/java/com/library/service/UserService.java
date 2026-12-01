package com.library.service;

import com.library.dto.CreateStaffRequest;
import com.library.dto.UpdateProfileRequest;
import com.library.dto.UserResponse;
import com.library.entity.Role;
import com.library.entity.User;
import com.library.entity.enums.RoleName;
import com.library.entity.enums.UserStatus;
import com.library.exception.BusinessRuleException;
import com.library.exception.DuplicateResourceException;
import com.library.exception.ResourceNotFoundException;
import com.library.repository.RoleRepository;
import com.library.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Profile self-service and administrative user management.
 *
 * <p>Every method returns {@link UserResponse}, never the {@code User} entity,
 * so a BCrypt hash can never reach a client.
 */
@Service
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository userRepository,
                       RoleRepository roleRepository,
                       PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
    }

    /** The authenticated user's own profile. */
    public UserResponse getById(Long userId) {
        return AuthService.toResponse(load(userId));
    }

    /**
     * Updates the caller's own name and phone.
     *
     * <p>Takes the user ID from the authenticated principal, never from the
     * request body - otherwise any member could edit anyone's profile.
     */
    @Transactional
    public UserResponse updateProfile(Long userId, UpdateProfileRequest request) {
        User user = load(userId);
        user.setFirstName(request.firstName().trim());
        user.setLastName(request.lastName().trim());
        user.setPhone((request.phone() == null || request.phone().isBlank())
                ? null : request.phone().trim());
        return AuthService.toResponse(user);
    }

    // ------------------------------------------------------------------
    //  ADMIN
    // ------------------------------------------------------------------

    /** Every user. Admin only - enforced by the /api/admin/** URL rule. */
    public List<UserResponse> getAllUsers() {
        return userRepository.findAll().stream()
                .map(AuthService::toResponse)
                .toList();
    }

    /**
     * Creates a LIBRARIAN or ADMIN account.
     *
     * <p>The only path by which a privileged account can come into existence.
     * Public registration always produces a MEMBER, so escalation requires an
     * existing admin.
     */
    @Transactional
    public UserResponse createStaff(CreateStaffRequest request) {
        String email = request.email().trim().toLowerCase();

        if (userRepository.existsByEmail(email)) {
            throw new DuplicateResourceException("User", "email", email);
        }

        User user = new User(
                request.firstName().trim(),
                request.lastName().trim(),
                email,
                passwordEncoder.encode(request.password())
        );

        Role role = roleRepository.findByName(request.role())
                .orElseThrow(() -> new ResourceNotFoundException("Role", request.role()));
        user.addRole(role);

        return AuthService.toResponse(userRepository.save(user));
    }

    /**
     * Suspends or reinstates an account.
     *
     * @param actingAdminId the admin making the change, so they cannot lock
     *                      themselves out - suspending the last reachable admin
     *                      account would leave nobody able to undo it
     */
    @Transactional
    public UserResponse updateStatus(Long targetUserId, UserStatus status, Long actingAdminId) {
        if (targetUserId.equals(actingAdminId) && status != UserStatus.ACTIVE) {
            throw new BusinessRuleException("CANNOT_SUSPEND_SELF",
                    "You cannot change your own account out of ACTIVE status.");
        }

        User user = load(targetUserId);
        user.setStatus(status);
        return AuthService.toResponse(user);
    }

    /**
     * Grants an additional role to an existing user.
     *
     * <p>Roles are additive because {@code User.roles} is a Set: a head
     * librarian can hold LIBRARIAN and ADMIN at once, which is exactly why the
     * Phase 1 schema modelled this as many-to-many rather than a single column.
     */
    @Transactional
    public UserResponse grantRole(Long userId, RoleName roleName) {
        User user = load(userId);
        Role role = roleRepository.findByName(roleName)
                .orElseThrow(() -> new ResourceNotFoundException("Role", roleName));

        if (!user.getRoles().add(role)) {
            throw new BusinessRuleException("ROLE_ALREADY_GRANTED",
                    "User already holds the %s role.".formatted(roleName));
        }
        return AuthService.toResponse(user);
    }

    private User load(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", userId));
    }
}
