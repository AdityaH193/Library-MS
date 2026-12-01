package com.library.dto;

/**
 * One month of lending activity.
 *
 * @param month             ISO-style "2026-09" label, formatted in Java from the
 *                          year/month the database grouped on, so the format
 *                          does not depend on database date settings
 * @param returnedLateCount loans from this month that came back after their due
 *                          date - a retrospective measure, distinct from the
 *                          live overdue count
 */
public record MonthlyTrendDto(
        String month,
        int year,
        int monthNumber,
        long borrowCount,
        long returnedLateCount
) {
}
