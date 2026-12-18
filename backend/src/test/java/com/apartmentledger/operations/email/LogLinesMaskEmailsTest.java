package com.apartmentledger.operations.email;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * L3: no log line in backend/src/main/java prints an email address unmasked. A log call whose arguments mention
 * getEmail(), *Email(), email, toEmail or identifier fails this test unless each one is inside Emails.mask(...).
 */
class LogLinesMaskEmailsTest {

    private static final Pattern LOG_CALL = Pattern.compile("\\blog\\.(trace|debug|info|warn|error)\\(");
    private static final Pattern EMAIL_ARG = Pattern.compile(
            "\\b(\\w*Email\\(\\)|(email|toEmail|identifier)\\b)");

    @Test
    void everyEmailInALogLineIsMasked() throws IOException {
        List<String> problems = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                problems.addAll(unmasked(Files.readString(file), file.toString()));
            }
        }
        assertTrue(problems.isEmpty(), "Wrap these in Emails.mask(...):\n" + String.join("\n", problems));
    }

    @Test
    void theScannerCatchesWhatItShould() {
        assertEquals(1, unmasked("log.info(\"Sent to {}\", user.getEmail());", "x").size());
        assertEquals(1, unmasked("log.warn(\"x {} {}\",\n  Emails.mask(a), toEmail);", "x").size());
        assertEquals(1, unmasked("log.error(\"x {}\", event.residentEmail(), e);", "x").size());
        assertEquals(1, unmasked("log.debug(\"otp for {}\", identifier);", "x").size());
        assertEquals(0, unmasked("log.info(\"Sent to {}\", Emails.mask(user.getEmail()));", "x").size());
        assertEquals(0, unmasked("log.info(\"x {}\", com.apartmentledger.common.Emails.mask(identifier));", "x").size());
        assertEquals(0, unmasked("log.info(\"an email to {} was sent (identifier hidden)\", count);", "x").size());
        assertEquals(0, unmasked("log.info(\"{} configured\", emails.size());", "x").size());
    }

    static List<String> unmasked(String source, String file) {
        List<String> problems = new ArrayList<>();
        Matcher m = LOG_CALL.matcher(source);
        while (m.find()) {
            int end = closing(source, m.end());
            String args = stripMask(stripStrings(source.substring(m.end(), end)));
            if (EMAIL_ARG.matcher(args).find()) {
                int line = source.substring(0, m.start()).split("\n", -1).length;
                problems.add(file + ":" + line);
            }
        }
        return problems;
    }

    /** Index of the parenthesis that closes the one before {@code from}. */
    private static int closing(String s, int from) {
        int depth = 1;
        boolean quoted = false;
        for (int i = from; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && quoted) { i++; continue; }
            if (c == '"') quoted = !quoted;
            if (quoted) continue;
            if (c == '(') depth++;
            if (c == ')' && --depth == 0) return i;
        }
        return s.length();
    }

    private static String stripStrings(String s) {
        return s.replaceAll("\"(\\\\.|[^\"\\\\])*\"", "\"\"");
    }

    /** Removes every Emails.mask(...) call, nested parentheses included. */
    private static String stripMask(String s) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (true) {
            int at = s.indexOf("Emails.mask(", i);
            if (at < 0) {
                out.append(s.substring(i));
                return out.toString();
            }
            out.append(s, i, at);
            i = closing(s, at + "Emails.mask(".length()) + 1;
        }
    }
}
