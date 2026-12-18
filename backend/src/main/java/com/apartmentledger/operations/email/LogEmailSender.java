package com.apartmentledger.operations.email;

import com.apartmentledger.common.Emails;
import lombok.extern.slf4j.Slf4j;

/** Development: writes that an email would go, never its body (OTP codes are in it). */
@Slf4j
public class LogEmailSender implements EmailSender {
    @Override
    public void send(EmailMessage m) {
        log.info("Email not sent (EMAIL_PROVIDER=log): to {}, {}, \"{}\"{}", Emails.mask(m.to()), m.category(), m.subject(),
                m.attachments().isEmpty() ? "" : ", " + m.attachments().size() + " attachment(s)");
    }
}
