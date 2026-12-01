package com.library.config;

import com.library.entity.Role;
import com.library.entity.User;
import com.library.entity.enums.RoleName;
import com.library.repository.RoleRepository;
import com.library.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;

/**
 * Makes a brand-new database usable.
 *
 * <p>Two things have to exist before the API can do anything at all, and
 * neither of them can be created through the API itself:
 *
 * <ol>
 *   <li><b>The three roles.</b> {@code AuthService.register} looks up
 *       {@code RoleName.MEMBER} and fails with ROLE_NOT_FOUND if the row is
 *       missing - so on an empty schema nobody can even sign up. The roles
 *       used to be seeded only by {@code data-dev.sql}, which the {@code dev}
 *       profile loads into H2 and the real MySQL profile never runs.</li>
 *   <li><b>A first administrator.</b> {@code /api/admin/users} is the only way
 *       to create staff and it already requires ADMIN, so the very first admin
 *       is a chicken-and-egg problem that has to be solved outside the API.</li>
 * </ol>
 *
 * <p>Both steps are idempotent: this runs on every start and does nothing once
 * the rows are present. The admin step additionally does nothing unless
 * {@code app.bootstrap.admin-email} and {@code app.bootstrap.admin-password}
 * are configured AND no administrator exists yet, so it cannot silently mint a
 * privileged account on an established system.
 */
@Component
public class DataBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataBootstrap.class);

    @PersistenceContext
    private EntityManager entityManager;

    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final String adminEmail;
    private final String adminPassword;
    private final String adminFirstName;
    private final String adminLastName;

    public DataBootstrap(RoleRepository roleRepository,
                         UserRepository userRepository,
                         PasswordEncoder passwordEncoder,
                         @Value("${app.bootstrap.admin-email:}") String adminEmail,
                         @Value("${app.bootstrap.admin-password:}") String adminPassword,
                         @Value("${app.bootstrap.admin-first-name:System}") String adminFirstName,
                         @Value("${app.bootstrap.admin-last-name:Administrator}") String adminLastName) {
        this.roleRepository = roleRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.adminEmail = adminEmail;
        this.adminPassword = adminPassword;
        this.adminFirstName = adminFirstName;
        this.adminLastName = adminLastName;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        backfillItemTypes();
        seedRoles();
        seedFirstAdmin();
    }

    /**
     * Gives every pre-hierarchy book row a discriminator.
     *
     * <p>When the item-type hierarchy was introduced, {@code books} already held
     * titles. Hibernate adds {@code item_type} with a DEFAULT of GENERAL, which
     * MySQL applies to existing rows as it alters the table - so in practice
     * this finds nothing to do.
     *
     * <p>It runs anyway because the failure it guards against is severe and
     * silent: a row whose discriminator is NULL cannot be turned back into an
     * object, so the symptom is titles vanishing from the catalogue rather than
     * an error anyone would notice at startup. A native UPDATE is the only way
     * to reach such rows - JPQL is expressed in terms of entities, and these
     * rows are exactly the ones that cannot be mapped to one.
     */
    private void backfillItemTypes() {
        int fixed = entityManager
                .createNativeQuery("UPDATE books SET item_type = 'GENERAL' "
                                   + "WHERE item_type IS NULL OR item_type = ''")
                .executeUpdate();
        if (fixed > 0) {
            log.warn("Backfilled item_type=GENERAL on {} pre-existing book row(s)", fixed);
        }
    }

    /** Inserts any RoleName the database is missing. Safe to repeat. */
    private void seedRoles() {
        Arrays.stream(RoleName.values())
                .filter(name -> roleRepository.findByName(name).isEmpty())
                .forEach(name -> {
                    roleRepository.save(new Role(name));
                    log.info("Bootstrapped missing role: {}", name);
                });
    }

    /**
     * Creates the first administrator, once, from configuration.
     *
     * <p>Guarded three ways: the credentials must be configured, the account
     * must not already exist, and there must be no administrator in the system
     * yet. Leaving the properties unset on an established deployment is the
     * normal case and does nothing.
     */
    private void seedFirstAdmin() {
        if (adminEmail.isBlank() || adminPassword.isBlank()) {
            return;
        }

        String email = adminEmail.trim().toLowerCase();

        if (userRepository.countByRoleName(RoleName.ADMIN) > 0) {
            log.debug("app.bootstrap.admin-email is set but an administrator already "
                      + "exists; skipping.");
            return;
        }
        if (userRepository.existsByEmail(email)) {
            log.warn("Cannot bootstrap administrator: {} already exists as a non-admin "
                     + "account. Grant it the ADMIN role instead.", email);
            return;
        }

        User admin = new User(adminFirstName.trim(), adminLastName.trim(), email,
                passwordEncoder.encode(adminPassword));

        // An admin is also a library member: it keeps every member-scoped
        // endpoint (loans, fines, recommendations) working for the account.
        roleRepository.findByName(RoleName.ADMIN).ifPresent(admin::addRole);
        roleRepository.findByName(RoleName.MEMBER).ifPresent(admin::addRole);

        userRepository.save(admin);
        log.warn("Bootstrapped the first ADMIN account: {}. Sign in and change the "
                 + "password, then clear app.bootstrap.admin-password.", email);
    }
}
