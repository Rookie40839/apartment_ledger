package com.apartmentledger.operations.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.ses.model.*;

import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class SesEmailService {

    private final Optional<SesClient> sesClient;

    @Value("${app.aws.ses.from-email}")
    private String fromEmail;

    public void sendEmail(String toEmail, String subject, String htmlBody) {
        if (sesClient.isEmpty()) {
            log.warn("AWS SES is disabled. Mock sending email to {}: {}", toEmail, subject);
            return;
        }

        try {
            SendEmailRequest request = SendEmailRequest.builder()
                    .source(fromEmail)
                    .destination(Destination.builder().toAddresses(toEmail).build())
                    .message(Message.builder()
                            .subject(Content.builder().data(subject).charset("UTF-8").build())
                            .body(Body.builder()
                                    .html(Content.builder().data(htmlBody).charset("UTF-8").build())
                                    .build())
                            .build())
                    .build();

            sesClient.get().sendEmail(request);
            log.info("Email sent to {}", toEmail);
        } catch (SesException e) {
            log.error("Failed to send email to {}", toEmail, e);
            throw new RuntimeException("Email sending failed", e);
        }
    }
}
