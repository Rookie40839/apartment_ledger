package com.apartmentledger.accounting.service;

import com.apartmentledger.common.AppTime;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** W5: the months maintenance can be billed for, as their first day: two months back to the next one, in IST. */
final class BillingMonths {

    private static final DateTimeFormatter LABEL = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

    private BillingMonths() {
    }

    static LocalDate current() {
        return AppTime.today().withDayOfMonth(1);
    }

    static LocalDate earliest() {
        return current().minusMonths(2);
    }

    static LocalDate latest() {
        return current().plusMonths(1);
    }

    static String label(LocalDate month) {
        return LABEL.format(month);
    }
}
