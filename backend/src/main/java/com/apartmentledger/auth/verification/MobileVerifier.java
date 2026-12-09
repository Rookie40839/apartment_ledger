package com.apartmentledger.auth.verification;

import java.util.Optional;

/** Turns a proof of phone ownership into the phone number it proves, if the proof is genuine and fresh. */
public interface MobileVerifier {

    /** @return the verified number in E.164 form (e.g. +919876543210), or empty if the proof is invalid or stale */
    Optional<String> verifiedPhone(String proof);
}
