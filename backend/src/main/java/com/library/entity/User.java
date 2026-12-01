package com.library.entity;

import com.library.entity.enums.UserStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

/**
 * Anyone who can sign in: an admin, a librarian or a borrowing member.
 *
 * <p>Table is named "users" because USER is a reserved word in MySQL 8 and an
 * unquoted {@code user} table breaks DDL generation.
 *
 * <p>Authentication itself arrives in Phase 2. The {@code password} field exists
 * now only so the schema is stable from day one; it will hold a BCrypt hash and
 * must never hold a plaintext password.
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "first_name", nullable = false, length = 100)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 100)
    private String lastName;

    /** Doubles as the login identifier, hence UNIQUE. */
    @Column(nullable = false, unique = true, length = 150)
    private String email;

    /**
     * BCrypt hash, populated in Phase 2. Length 100 leaves room for the 60-char
     * BCrypt output plus any future algorithm prefix.
     */
    @Column(nullable = false, length = 100)
    private String password;

    @Column(length = 20)
    private String phone;

    @Column(name = "membership_date", nullable = false)
    private LocalDate membershipDate = LocalDate.now();

    // VARCHAR rather than MySQL's native ENUM type: Hibernate cannot match a
    // native enum against its expected metadata, so it re-issues ALTER TABLE on
    // every startup (a full table rebuild in MySQL) and would defeat
    // ddl-auto=validate in Phase 5. Adding a new constant now needs no DDL.
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status = UserStatus.ACTIVE;

    /*
     * MANY users <-> MANY roles, through the join table user_roles.
     *
     * Why not a single role_id column? Because a head librarian is realistically
     * both LIBRARIAN and ADMIN. With one column you would have to create a
     * second account for the same person to grant the extra capability.
     *
     * EAGER here is a deliberate exception to the LAZY default used elsewhere:
     * Spring Security needs a user's authorities at authentication time, which
     * happens outside any open persistence context. A lazy set would throw
     * LazyInitializationException. The set is at most three small rows, so the
     * usual cost argument against EAGER does not apply.
     *
     * Cascade is PERSIST/MERGE only, never REMOVE: deleting a user must not
     * delete the shared ADMIN role out from under every other admin.
     */
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
            name = "user_roles",
            joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id")
    )
    private Set<Role> roles = new HashSet<>();

    protected User() {
        // Required no-arg constructor for JPA.
    }

    public User(String firstName, String lastName, String email, String password) {
        this.firstName = firstName;
        this.lastName = lastName;
        this.email = email;
        this.password = password;
    }

    public void addRole(Role role) {
        roles.add(role);
    }

    public String getFullName() {
        return firstName + " " + lastName;
    }

    public Long getId() {
        return id;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public LocalDate getMembershipDate() {
        return membershipDate;
    }

    public void setMembershipDate(LocalDate membershipDate) {
        this.membershipDate = membershipDate;
    }

    public UserStatus getStatus() {
        return status;
    }

    public void setStatus(UserStatus status) {
        this.status = status;
    }

    public Set<Role> getRoles() {
        return roles;
    }
}
