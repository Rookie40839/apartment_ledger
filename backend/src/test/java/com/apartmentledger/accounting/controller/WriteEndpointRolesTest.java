package com.apartmentledger.accounting.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.security.access.prepost.PreAuthorize;

/** Pins who may call the money-moving endpoints added in F8/F10: never AUDITOR, never RESIDENT. */
class WriteEndpointRolesTest {

    static final String WRITERS = "hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')";

    static Stream<Arguments> writeEndpoints() {
        return Stream.of(
                Arguments.of(AdminAccountingController.class, "recordManualJournal"),
                Arguments.of(AdminAccountingController.class, "confirmPayment"),
                Arguments.of(AdminAccountingController.class, "rejectPayment"));
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("writeEndpoints")
    void writeEndpointExcludesAuditor(Class<?> controller, String methodName) {
        Method m = Arrays.stream(controller.getDeclaredMethods()).filter(x -> x.getName().equals(methodName)).findFirst().orElseThrow();
        PreAuthorize rule = m.getAnnotation(PreAuthorize.class);
        assertNotNull(rule, methodName + " needs its own @PreAuthorize; the class rule lets AUDITOR in");
        assertEquals(WRITERS, rule.value());
    }

    /** W4: giving up money owed is the committee's decision, so not even ACCOUNTANT. */
    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"writeOffBill", "reverseBillWriteOff"})
    void writeOffsAreForAdminsOnly(String methodName) {
        Method m = Arrays.stream(AdminAccountingController.class.getDeclaredMethods())
                .filter(x -> x.getName().equals(methodName)).findFirst().orElseThrow();
        assertEquals("hasAnyRole('SUPER_ADMIN', 'ADMIN')", m.getAnnotation(PreAuthorize.class).value());
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("readEndpoints")
    void readEndpointsAreOpenToAuditorThroughTheClassRule(Class<?> controller, String methodName) {
        Method m = Arrays.stream(controller.getDeclaredMethods()).filter(x -> x.getName().equals(methodName)).findFirst().orElseThrow();
        assertEquals(null, m.getAnnotation(PreAuthorize.class));
        assertTrue(controller.getAnnotation(PreAuthorize.class).value().contains("'AUDITOR'"));
    }

    static Stream<Arguments> readEndpoints() {
        return Stream.of(
                Arguments.of(AdminAccountingController.class, "listManualJournals"),
                Arguments.of(AdminAccountingController.class, "listBillWriteOffs"),
                Arguments.of(AdminAccountingController.class, "listFlaggedPayments"),
                Arguments.of(AdminAccountingController.class, "listSubmittedPayments"));
    }

    @org.junit.jupiter.api.Test
    void flatBillingIsForBillingWritersOnly() {
        String rule = FlatBillingController.class.getAnnotation(PreAuthorize.class).value();
        assertEquals(WRITERS, rule);
        assertFalse(rule.contains("AUDITOR"));
        for (Method m : FlatBillingController.class.getDeclaredMethods()) {
            assertEquals(null, m.getAnnotation(PreAuthorize.class), "class rule applies to " + m.getName());
        }
    }
}
