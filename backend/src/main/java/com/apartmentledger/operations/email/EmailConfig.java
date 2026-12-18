package com.apartmentledger.operations.email;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** L3: EMAIL_PROVIDER=brevo sends through Brevo; anything else (the default, log) only logs. */
@Configuration
public class EmailConfig {

    @Bean
    public EmailSender emailSender(
            @Value("${app.email.provider:log}") String provider,
            @Value("${app.email.brevo.base-url:https://api.brevo.com/v3}") String baseUrl,
            @Value("${app.email.brevo.api-key:}") String apiKey,
            @Value("${app.email.from-address:}") String fromAddress,
            @Value("${app.email.from-name:ApartmentLedger}") String fromName,
            @Value("${app.email.reply-to:}") String replyTo,
            @Value("${app.email.daily-limit:300}") long dailyLimit,
            @Value("${app.email.critical-reserve:60}") long criticalReserve,
            StringRedisTemplate redis, ObjectMapper json) {
        EmailSender sender;
        if ("brevo".equalsIgnoreCase(provider.trim())) {
            SimpleClientHttpRequestFactory timeouts = new SimpleClientHttpRequestFactory();
            timeouts.setConnectTimeout(Duration.ofSeconds(5));
            timeouts.setReadTimeout(Duration.ofSeconds(10));
            sender = new BrevoEmailSender(RestClient.builder().baseUrl(baseUrl).requestFactory(timeouts), apiKey,
                    fromAddress, fromName, replyTo, Duration.ofSeconds(1), json);
        } else {
            sender = new LogEmailSender();
        }
        return new BudgetedEmailSender(new EmailBudget(redis, dailyLimit, criticalReserve), sender);
    }
}
