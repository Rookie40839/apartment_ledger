package com.apartmentledger.auth.verification;

import com.apartmentledger.common.exception.BadRequestException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Enforces, when switched on, that a registering user proved they own the mobile number they gave. */
@Service
public class MobileVerificationService {

    private final boolean required;
    private final MobileVerifier verifier;

    public MobileVerificationService(@Value("${app.sms-verification.required:false}") boolean required,
                                     MobileVerifier verifier) {
        this.required = required;
        this.verifier = verifier;
    }

    public void requireVerified(String mobile, String proof) {
        if (!required) {
            return;
        }
        if (proof == null || proof.isBlank()) {
            throw new BadRequestException("Verify your mobile number with the SMS code first");
        }
        String verified = verifier.verifiedPhone(proof)
                .orElseThrow(() -> new BadRequestException("Mobile verification failed or expired. Please verify again."));
        if (!verified.equals(PhoneNumbers.toE164(mobile))) {
            throw new BadRequestException("The verified number does not match the mobile number entered");
        }
    }
}
