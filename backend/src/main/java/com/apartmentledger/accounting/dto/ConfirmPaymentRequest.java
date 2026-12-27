package com.apartmentledger.accounting.dto;

/**
 * L1: what the confirmer's screen said the confirm would do. Absent in app versions without the preview.
 * L2: {@code expectedCreditPaise} as well, when part of the money becomes credit.
 * {@code expectedLateFeeAddedPaise}: held-back late fees the screen showed. Absent in older app versions.
 */
public record ConfirmPaymentRequest(Long expectedLateFeeRemovedPaise, Long expectedCreditPaise,
                                    Long expectedLateFeeAddedPaise) {}
