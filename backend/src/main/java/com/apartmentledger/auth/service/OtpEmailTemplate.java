package com.apartmentledger.auth.service;

/** Subject and body of OTP emails. Package-private: only AuthService sends them. */
final class OtpEmailTemplate {

    private OtpEmailTemplate() {}

    static String subject(String purpose) {
        return switch (purpose) {
            case "LOGIN" -> "Your ApartmentLedger sign-in code";
            case "RESET_PASSWORD" -> "Reset your ApartmentLedger password";
            default -> "Your ApartmentLedger verification code";
        };
    }

    /** The same, for mail apps that do not show HTML. */
    static String text(String otp, int expiryMinutes) {
        return "Your ApartmentLedger code is: " + otp + "\n\nIt expires in " + expiryMinutes
                + " minutes and can be used once.\nIf you did not request this, you can ignore this email."
                + " Never share this code with anyone.";
    }

    static String html(String otp, int expiryMinutes) {
        return "<div style=\"font-family:Arial,sans-serif;max-width:480px\">"
                + "<p>Your ApartmentLedger code is:</p>"
                + "<p style=\"font-size:28px;letter-spacing:6px;font-weight:bold\">" + otp + "</p>"
                + "<p>It expires in " + expiryMinutes + " minutes and can be used once.</p>"
                + "<p style=\"color:#78716c\">If you did not request this, you can ignore this email. "
                + "Never share this code with anyone.</p></div>";
    }
}
