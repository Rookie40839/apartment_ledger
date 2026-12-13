package com.apartmentledger.common;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Formatting for reports and exports: rupee amounts from paise with Indian digit grouping
 * (12,34,567.00) and dates in IST.
 */
public final class IndianFormat {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", Locale.ENGLISH);

    private IndianFormat() {}

    /** 123456700 paise gives "12,34,567.00"; -150 gives "-1.50". */
    public static String amount(long paise) {
        boolean negative = paise < 0;
        // Long.MIN_VALUE has no positive counterpart; work on the unsigned digits instead.
        String digits = Long.toUnsignedString(negative ? -paise : paise);
        if (digits.length() < 3) {
            digits = "0".repeat(3 - digits.length()) + digits;
        }
        String rupees = digits.substring(0, digits.length() - 2);
        String fraction = digits.substring(digits.length() - 2);
        return (negative ? "-" : "") + group(rupees, ",") + "." + fraction;
    }

    /** "Rs. 12,34,567.00". Helvetica in the PDFs has no rupee sign, so "Rs." is used everywhere. */
    public static String rupees(long paise) {
        return "Rs. " + amount(paise);
    }

    /**
     * An Excel number format that shows this value with Indian grouping. Excel's own "#,##0" groups
     * in thousands, so the format is built for the value's number of digits with literal commas.
     */
    public static String excelFormat(long paise) {
        int digits = Long.toUnsignedString(Math.abs(paise / 100)).length();
        String placeholders = "#".repeat(Math.max(0, digits - 1)) + "0";
        return group(placeholders, "\\,") + ".00";
    }

    /** Groups an integer digit string: last three digits, then pairs (12,34,567). */
    static String group(String digits, String separator) {
        if (digits.length() <= 3) {
            return digits;
        }
        String head = digits.substring(0, digits.length() - 3);
        StringBuilder out = new StringBuilder();
        int first = head.length() % 2;
        if (first > 0) {
            out.append(head, 0, first);
        }
        for (int i = first; i < head.length(); i += 2) {
            if (out.length() > 0) {
                out.append(separator);
            }
            out.append(head, i, i + 2);
        }
        return out.append(separator).append(digits.substring(digits.length() - 3)).toString();
    }

    public static String date(LocalDate date) {
        return date == null ? "" : DATE.format(date);
    }

    /** The instant shown as an IST date. */
    public static String date(ZonedDateTime when) {
        return when == null ? "" : DATE.format(when.withZoneSameInstant(AppTime.ZONE));
    }

    /** The instant shown as IST date and time. */
    public static String dateTime(ZonedDateTime when) {
        return when == null ? "" : DATE_TIME.format(when.withZoneSameInstant(AppTime.ZONE)) + " IST";
    }
}
