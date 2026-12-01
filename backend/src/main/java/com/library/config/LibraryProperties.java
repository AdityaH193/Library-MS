package com.library.config;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;

/**
 * Type-safe binding for the {@code library.*} business rules.
 *
 * <p>Every lending rule lives here so the policy is readable in one place and
 * tunable without a recompile. Services read these values instead of embedding
 * literals like {@code 14} or {@code 5.00}, which is what keeps the rules from
 * drifting apart as more of them are added.
 */
@Validated
@ConfigurationProperties(prefix = "library")
public record LibraryProperties(Loan loan, Renewal renewal, Reservation reservation, Fine fine) {

    /** {@code library.loan.*} */
    public record Loan(
            @Min(1) int periodDays,
            @Min(1) int maxActivePerMember
    ) {
    }

    /** {@code library.renewal.*} */
    public record Renewal(
            @Min(0) int maxCount
    ) {
    }

    /** {@code library.reservation.*} */
    public record Reservation(
            @Min(1) int expiryDays
    ) {
    }

    /**
     * {@code library.fine.*}
     *
     * @param perDay charged per overdue day. BigDecimal, never double: binary
     *               floating point cannot represent 5.00 or 0.10 exactly, and
     *               the error compounds across a member's fine history.
     */
    public record Fine(
            @DecimalMin("0.0") BigDecimal perDay
    ) {
    }
}
