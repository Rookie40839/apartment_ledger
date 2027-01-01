package com.apartmentledger.accounting.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Totals over the society's bills, or over one month's, without void ones. {@code duePaise} is all that is still
 * owed and {@code overduePaise} the part of it past its due date. {@code months} are all the months that have
 * bills, newest first.
 */
public record BillSummaryResponse(long count, long billedPaise, long collectedPaise, long duePaise, long overduePaise,
                                  List<LocalDate> months) {
}
