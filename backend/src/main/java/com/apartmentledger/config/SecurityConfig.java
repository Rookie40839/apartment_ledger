package com.apartmentledger.config;

import com.apartmentledger.config.security.JwtAuthFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import org.springframework.web.cors.CorsConfigurationSource;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;
    private final CorsConfigurationSource corsConfigurationSource;

    private static final String[] PUBLIC_ENDPOINTS = {
            // Auth (v1)
            "/api/v1/auth/login",
            "/api/v1/auth/otp/send",
            "/api/v1/auth/otp/verify",
            "/api/v1/auth/otp/login",
            "/api/v1/auth/password/reset",
            "/api/v1/auth/google",
            "/api/v1/auth/refresh",
            "/api/v1/auth/invite/validate",
            "/api/v1/auth/admin-invite/validate",
            "/api/v1/invite/*/info",
            "/api/v1/invite/*/email-code",
            "/api/v1/invite/*/email-code/verify",
            "/api/v1/societies/register",
            "/api/v1/admin/register",
            "/api/v1/residents/register",
            "/api/v1/payments/webhook",
            // The website's demo form
            "/api/v1/demo-requests",
            // App info (public)
            "/api/v1/app/version-check",
            "/api/v1/app/config",
            // Infrastructure
            "/actuator/health",
            "/actuator/health/**",
            // Swagger / OpenAPI
            "/v3/api-docs/**",
            "/swagger-ui/**",
            "/swagger-ui.html"
    };

    /** Public only while Razorpay is switched on; the webhook checks Razorpay's signature itself. */
    private static final String[] RAZORPAY_WEBHOOKS = {
            "/api/v1/webhooks/razorpay",
            "/api/webhooks/razorpay"
    };

    @Value("${app.payments.razorpay.enabled:false}")
    private boolean razorpayEnabled;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers(PUBLIC_ENDPOINTS).permitAll();
                    if (razorpayEnabled) {
                        auth.requestMatchers(RAZORPAY_WEBHOOKS).permitAll();
                    }
                    auth.anyRequest().authenticated();
                })
                // No valid access token -> 401, the status both clients refresh on (Spring's default
                // here was 403). A signed-in caller without the role still gets 403.
                .exceptionHandling(e -> e.authenticationEntryPoint(
                        new org.springframework.security.web.authentication.HttpStatusEntryPoint(
                                org.springframework.http.HttpStatus.UNAUTHORIZED)))
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }
}
