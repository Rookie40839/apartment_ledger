package com.apartmentledger.auth.verification;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.apartmentledger.common.exception.BadRequestException;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class MobileVerificationTest {

    private static MobileVerifier proves(String phone) {
        return proof -> "good".equals(proof) ? Optional.of(phone) : Optional.empty();
    }

    @Test
    void offMeansNothingIsChecked() {
        MobileVerificationService service = new MobileVerificationService(false, proves("+919876543210"));
        assertDoesNotThrow(() -> service.requireVerified("12345", null));
    }

    @Test
    void requiredNeedsAProof() {
        MobileVerificationService service = new MobileVerificationService(true, proves("+919876543210"));
        assertThrows(BadRequestException.class, () -> service.requireVerified("9876543210", null));
        assertThrows(BadRequestException.class, () -> service.requireVerified("9876543210", "  "));
    }

    @Test
    void anInvalidOrStaleProofIsRejected() {
        MobileVerificationService service = new MobileVerificationService(true, proves("+919876543210"));
        assertThrows(BadRequestException.class, () -> service.requireVerified("9876543210", "forged"));
    }

    @Test
    void aProofForAnotherNumberIsRejected() {
        MobileVerificationService service = new MobileVerificationService(true, proves("+919876543210"));
        assertThrows(BadRequestException.class, () -> service.requireVerified("9123456789", "good"));
    }

    @Test
    void theNumberMayBeTypedInAnyCommonIndianFormat() {
        MobileVerificationService service = new MobileVerificationService(true, proves("+919876543210"));
        for (String typed : new String[] {"9876543210", "09876543210", "+91 98765 43210", "91-9876543210", "(+91) 98765-43210"}) {
            assertDoesNotThrow(() -> service.requireVerified(typed, "good"), typed);
        }
    }

    @Test
    void phoneNumberNormalisation() {
        assertEquals("+919876543210", PhoneNumbers.toE164("98765 43210"));
        assertEquals("+14155550123", PhoneNumbers.toE164("+1 415 555 0123"));
        assertEquals("", PhoneNumbers.toE164(null));
        assertEquals("12345", PhoneNumbers.toE164("12345"));
    }

    @Test
    void firebaseClaimsMustBeFreshAndFromPhoneSignIn() {
        long now = 2_000_000_000L;
        Map<String, Object> ok = Map.of("phone_number", "+919876543210", "auth_time", now - 60L,
                "firebase", Map.of("sign_in_provider", "phone"));
        assertEquals(Optional.of("+919876543210"), FirebaseMobileVerifier.acceptedPhone(ok, now));

        Map<String, Object> stale = Map.of("phone_number", "+919876543210", "auth_time", now - 601L,
                "firebase", Map.of("sign_in_provider", "phone"));
        assertTrue(FirebaseMobileVerifier.acceptedPhone(stale, now).isEmpty());

        Map<String, Object> wrongProvider = Map.of("phone_number", "+919876543210", "auth_time", now - 60L,
                "firebase", Map.of("sign_in_provider", "password"));
        assertTrue(FirebaseMobileVerifier.acceptedPhone(wrongProvider, now).isEmpty());

        Map<String, Object> noPhone = Map.of("auth_time", now - 60L, "firebase", Map.of("sign_in_provider", "phone"));
        assertTrue(FirebaseMobileVerifier.acceptedPhone(noPhone, now).isEmpty());
    }
}
