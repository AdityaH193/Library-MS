package com.library.entity;

import com.library.entity.enums.FineReason;
import com.library.entity.enums.FineStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Money a member owes as a consequence of one loan.
 *
 * <p>Phase 1 defines the mapping only; fine calculation arrives in Phase 2.
 */
@Entity
@Table(name = "fines")
public class Fine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /*
     * ONE fine -> ONE borrowing. This is the owning side, so the FK column
     * borrowing_id lives here.
     *
     * unique = true is what actually makes this one-to-one at the DATABASE
     * level. The @OneToOne annotation alone only tells Hibernate how to map the
     * field; without the UNIQUE constraint, nothing stops a second fine row
     * pointing at the same borrowing and quietly breaking the invariant.
     */
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "borrowing_id", nullable = false, unique = true)
    private Borrowing borrowing;

    /*
     * BigDecimal, never double or float.
     *
     * Binary floating point cannot represent decimal fractions like 0.10
     * exactly, so money arithmetic accumulates rounding error - the classic
     * result being a balance of 0.30000000000000004. precision = 10, scale = 2
     * maps to DECIMAL(10,2): exact, with two decimal places.
     */
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    // VARCHAR rather than MySQL's native ENUM type: Hibernate cannot match a
    // native enum against its expected metadata, so it re-issues ALTER TABLE on
    // every startup (a full table rebuild in MySQL) and would defeat
    // ddl-auto=validate in Phase 5. Adding a new constant now needs no DDL.
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FineReason reason;

    // VARCHAR rather than MySQL's native ENUM type: Hibernate cannot match a
    // native enum against its expected metadata, so it re-issues ALTER TABLE on
    // every startup (a full table rebuild in MySQL) and would defeat
    // ddl-auto=validate in Phase 5. Adding a new constant now needs no DDL.
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FineStatus status = FineStatus.UNPAID;

    @Column(name = "issued_date", nullable = false)
    private LocalDate issuedDate = LocalDate.now();

    /** NULL until settled. */
    @Column(name = "paid_date")
    private LocalDate paidDate;

    protected Fine() {
        // Required no-arg constructor for JPA.
    }

    public Fine(Borrowing borrowing, BigDecimal amount, FineReason reason) {
        this.borrowing = borrowing;
        this.amount = amount;
        this.reason = reason;
    }

    public Long getId() {
        return id;
    }

    public Borrowing getBorrowing() {
        return borrowing;
    }

    public void setBorrowing(Borrowing borrowing) {
        this.borrowing = borrowing;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public FineReason getReason() {
        return reason;
    }

    public void setReason(FineReason reason) {
        this.reason = reason;
    }

    public FineStatus getStatus() {
        return status;
    }

    public void setStatus(FineStatus status) {
        this.status = status;
    }

    public LocalDate getIssuedDate() {
        return issuedDate;
    }

    public void setIssuedDate(LocalDate issuedDate) {
        this.issuedDate = issuedDate;
    }

    public LocalDate getPaidDate() {
        return paidDate;
    }

    public void setPaidDate(LocalDate paidDate) {
        this.paidDate = paidDate;
    }
}
