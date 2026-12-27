package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.ExpenseRequest;
import com.apartmentledger.accounting.entity.Expense;
import com.apartmentledger.accounting.repository.ExpenseCategoryRepository;
import com.apartmentledger.accounting.repository.ExpenseRepository;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.operations.service.S3StorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExpenseInvoiceTest {

    @Mock ExpenseRepository expenseRepository;
    @Mock ExpenseCategoryRepository expenseCategoryRepository;
    @Mock LedgerService ledgerService;
    @Mock S3StorageService s3StorageService;
    @InjectMocks ExpenseService service;

    UUID societyId;

    @BeforeEach
    void setUp() {
        societyId = UUID.randomUUID();
    }

    @Test
    void uploadUrlKeyIsSocietyScopedAndSanitized() {
        when(s3StorageService.generateUploadPresignedUrl(anyString(), anyString())).thenReturn("https://s3/put");
        Map<String, String> r = service.getInvoiceUploadUrl(societyId, "../../evil name?.pdf", "application/pdf", 1000);
        assertTrue(r.get("s3Key").startsWith("societies/" + societyId + "/expenses/"));
        assertFalse(r.get("s3Key").contains(".."));
        assertTrue(r.get("s3Key").endsWith("/evil_name_.pdf"));
        assertEquals("https://s3/put", r.get("url"));
    }

    @Test
    void uploadUrlRejectsBadTypeAndSize() {
        assertThrows(BadRequestException.class, () -> service.getInvoiceUploadUrl(societyId, "a.exe", "application/x-msdownload", 10));
        assertThrows(BadRequestException.class, () -> service.getInvoiceUploadUrl(societyId, "a.pdf", "application/pdf", 0));
        assertThrows(BadRequestException.class, () -> service.getInvoiceUploadUrl(societyId, "a.pdf", "application/pdf", 5L * 1024 * 1024 + 1));
        verifyNoInteractions(s3StorageService);
    }

    @Test
    void recordExpenseRejectsKeyFromAnotherSociety() {
        ExpenseRequest req = request();
        req.setInvoiceS3Key("societies/" + UUID.randomUUID() + "/expenses/x/a.pdf");
        assertEquals("Invalid invoice reference",
                assertThrows(BadRequestException.class, () -> service.recordExpense(req, UUID.randomUUID())).getMessage());
        verify(expenseRepository, never()).save(any());
    }

    @Test
    void recordExpenseRejectsTraversalKey() {
        ExpenseRequest req = request();
        req.setInvoiceS3Key("societies/" + societyId + "/expenses/../other/a.pdf");
        assertEquals("Invalid invoice reference",
                assertThrows(BadRequestException.class, () -> service.recordExpense(req, UUID.randomUUID())).getMessage());
    }

    @Test
    void downloadUrlIsHiddenFromOtherSocieties() {
        UUID id = UUID.randomUUID();
        Expense e = new Expense();
        e.setSocietyId(UUID.randomUUID());
        e.setInvoiceS3Key("k");
        when(expenseRepository.findById(id)).thenReturn(Optional.of(e));
        assertThrows(ResourceNotFoundException.class, () -> service.getInvoiceDownloadUrl(societyId, id));
    }

    @Test
    void downloadUrlForOwnExpense() {
        UUID id = UUID.randomUUID();
        Expense e = new Expense();
        e.setSocietyId(societyId);
        e.setInvoiceS3Key("societies/x/expenses/y/a.pdf");
        when(expenseRepository.findById(id)).thenReturn(Optional.of(e));
        when(s3StorageService.generateDownloadPresignedUrl("societies/x/expenses/y/a.pdf")).thenReturn("https://s3/get");
        assertEquals("https://s3/get", service.getInvoiceDownloadUrl(societyId, id));
    }

    @Test
    void downloadUrlWithoutInvoiceIsNotFound() {
        UUID id = UUID.randomUUID();
        Expense e = new Expense();
        e.setSocietyId(societyId);
        when(expenseRepository.findById(id)).thenReturn(Optional.of(e));
        assertThrows(ResourceNotFoundException.class, () -> service.getInvoiceDownloadUrl(societyId, id));
    }

    private ExpenseRequest request() {
        ExpenseRequest r = new ExpenseRequest();
        r.setSocietyId(societyId);
        r.setCategoryId(UUID.randomUUID());
        var category = new com.apartmentledger.accounting.entity.ExpenseCategory();
        category.setSocietyId(societyId);
        when(expenseCategoryRepository.findById(r.getCategoryId())).thenReturn(Optional.of(category));
        r.setExpenseDate(LocalDate.now());
        r.setAmountPaise(1000L);
        r.setDescription("d");
        return r;
    }
}
