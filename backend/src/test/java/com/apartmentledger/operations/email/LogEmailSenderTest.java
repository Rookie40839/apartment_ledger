package com.apartmentledger.operations.email;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class LogEmailSenderTest {

    @Test
    void logsTheMaskedRecipientAndSubjectNeverTheBody(CapturedOutput out) {
        new LogEmailSender().send(EmailMessage.of(EmailCategory.CRITICAL, "otp", "resident@example.test",
                "Your sign-in code", "<p>Your code is 482913</p>").withText("482913"));
        assertTrue(out.getAll().contains("to r***@example.test, CRITICAL, \"Your sign-in code\""), out.getAll());
        assertFalse(out.getAll().contains("resident@example.test"));
        assertFalse(out.getAll().contains("482913"));
    }
}
