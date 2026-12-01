package com.library.dto;

import com.library.entity.enums.BookCopyStatus;
import jakarta.validation.constraints.NotNull;

/**
 * Request to change a copy's shelf status.
 *
 * <p>Binding to the enum means an unknown value is rejected by Jackson before
 * any service code runs, so the status column can never receive a string outside
 * the five legal states.
 *
 * <p>Note that BORROWED, although a valid enum constant, is refused by the
 * service: that state belongs to the borrowing workflow, not to manual edits.
 */
public record BookCopyStatusRequest(

        @NotNull(message = "Status is required")
        BookCopyStatus status
) {
}
