package com.apartmentledger.operations.dto;

import java.util.UUID;

/**
 * One window of the admin dashboard's building. state is PAID (this month's bills are paid and nothing
 * else is owed), DUE (owes money, none of it late), BEHIND (an unpaid bill is past its due date) or
 * NO_BILL (owes nothing, and has no bill for this month). aptCode is the one on those bills, null with NO_BILL.
 */
public record FlatLight(UUID flatId, String label, String block, Integer floor, String state, String aptCode) {}
