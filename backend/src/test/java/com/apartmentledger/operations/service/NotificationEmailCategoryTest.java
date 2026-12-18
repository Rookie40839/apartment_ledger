package com.apartmentledger.operations.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.apartmentledger.operations.email.EmailCategory;
import org.junit.jupiter.api.Test;

class NotificationEmailCategoryTest {
    /** L3: the category each notification's email gets (the PR lists the same mapping). */
    @Test
    void notificationTypesMapToTheirCategory() {
        assertEquals(EmailCategory.BULK, NotificationService.categoryOf("BILL_DUE_REMINDER"));
        assertEquals(EmailCategory.BULK, NotificationService.categoryOf("BILL_OVERDUE_REMINDER"));
        assertEquals(EmailCategory.BULK, NotificationService.categoryOf("MEETING_REMINDER"));
        assertEquals(EmailCategory.BULK, NotificationService.categoryOf("ADMIN_DIGEST"));
        assertEquals(EmailCategory.BULK, NotificationService.categoryOf("BILL_GENERATED"));
        assertEquals(EmailCategory.NORMAL, NotificationService.categoryOf("PAYMENT_RECEIVED"));
        assertEquals(EmailCategory.NORMAL, NotificationService.categoryOf("PAYMENT_REJECTED"));
        assertEquals(EmailCategory.NORMAL, NotificationService.categoryOf("COMPLAINT_UPDATE"));
        assertEquals(EmailCategory.NORMAL, NotificationService.categoryOf("RECURRING_EXPENSES_FAILED"));
        assertEquals(EmailCategory.NORMAL, NotificationService.categoryOf(null));
    }
}
