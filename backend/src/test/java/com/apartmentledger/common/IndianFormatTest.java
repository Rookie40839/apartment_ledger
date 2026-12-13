package com.apartmentledger.common;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import org.junit.jupiter.api.Test;

class IndianFormatTest {

    @Test
    void amountsUseIndianGroupingFromPaise() {
        assertEquals("0.00", IndianFormat.amount(0));
        assertEquals("0.05", IndianFormat.amount(5));
        assertEquals("999.99", IndianFormat.amount(99_999));
        assertEquals("1,000.00", IndianFormat.amount(100_000));
        assertEquals("99,999.00", IndianFormat.amount(9_999_900));
        assertEquals("1,00,000.00", IndianFormat.amount(10_000_000));
        assertEquals("12,34,567.00", IndianFormat.amount(123_456_700));
        assertEquals("1,23,45,678.90", IndianFormat.amount(1_234_567_890));
        assertEquals("-1,50,000.50", IndianFormat.amount(-15_000_050));
        assertEquals("Rs. 12,34,567.00", IndianFormat.rupees(123_456_700));
        assertEquals("-92,23,37,20,36,85,47,758.08", IndianFormat.amount(Long.MIN_VALUE));
    }

    @Test
    void excelFormatsMatchTheNumberOfDigits() {
        assertEquals("0.00", IndianFormat.excelFormat(5));
        assertEquals("##0.00", IndianFormat.excelFormat(99_999));
        assertEquals("#\\,##0.00", IndianFormat.excelFormat(100_000));
        assertEquals("##\\,##\\,##0.00", IndianFormat.excelFormat(123_456_700));
        assertEquals("##\\,##\\,##0.00", IndianFormat.excelFormat(-123_456_700));
    }

    @Test
    void datesAreShownInIst() {
        assertEquals("05 Dec 2026", IndianFormat.date(LocalDate.of(2026, 12, 5)));
        // 20:00 UTC on 12 Dec is 01:30 on 13 Dec in India.
        ZonedDateTime utc = ZonedDateTime.of(2026, 12, 12, 20, 0, 0, 0, ZoneOffset.UTC);
        assertEquals("13 Dec 2026", IndianFormat.date(utc));
        assertEquals("13 Dec 2026, 01:30 IST", IndianFormat.dateTime(utc));
    }
}
