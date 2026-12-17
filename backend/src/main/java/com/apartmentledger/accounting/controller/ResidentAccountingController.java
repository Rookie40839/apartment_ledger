package com.apartmentledger.accounting.controller;

import com.apartmentledger.accounting.dto.AdvanceBalanceResponse;
import com.apartmentledger.accounting.dto.FlatLedgerEntryDto;
import com.apartmentledger.accounting.service.AdvanceService;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.accounting.service.LedgerService;
import com.apartmentledger.accounting.service.PdfReceiptService;
import org.springframework.http.HttpHeaders;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.common.exception.ForbiddenException;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping(value = "/api/v1/resident/accounting", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@PreAuthorize("hasRole('RESIDENT')")
public class ResidentAccountingController {

    private final BillRepository billRepository;
    private final PaymentRepository paymentRepository;
    private final ResidentRepository residentRepository;
    private final LedgerService ledgerService;
    private final AdvanceService advanceService;
    private final PdfReceiptService pdfReceiptService;
    private final com.apartmentledger.accounting.service.PaymentDetailsService paymentDetailsService;
    private final com.apartmentledger.accounting.service.SubmittedPaymentService submittedPaymentService;
    private final com.apartmentledger.accounting.service.ReportPdfService reportPdfService;
    private final com.apartmentledger.auth.repository.FlatRepository flatRepository;
    private final com.apartmentledger.auth.repository.SocietyRepository societyRepository;

    @GetMapping(value = {"/bills/flat", "/bills/flat/{flatId}"})
    public ResponseEntity<List<Bill>> getMyBills(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                 @PathVariable(required = false) UUID flatId) {
        Resident resident = residentRepository.findById(principal.userId())
                .orElseThrow(() -> new RuntimeException("Resident not found"));
        if (flatId != null && !flatId.equals(resident.getFlatId())) {
            throw new ForbiddenException("Access denied: flat mismatch");
        }
        return ResponseEntity.ok(billRepository.findByFlatIdOrderByBillingMonthDesc(resident.getFlatId()));
    }

    @GetMapping("/ledger")
    public ResponseEntity<List<FlatLedgerEntryDto>> getMyLedger(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        if (principal.flatId() == null) {
            throw new BadRequestException("No flat associated with resident");
        }
        return ResponseEntity.ok(ledgerService.getFlatLedger(principal.societyId(), principal.flatId()));
    }

    /**
     * RES-04: the caller's own flat statement as a PDF. The flat and society come only from the
     * JWT, so there is no way to ask for another flat's statement.
     */
    @GetMapping(value = "/ledger/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> getMyLedgerPdf(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        if (principal.flatId() == null) {
            throw new BadRequestException("No flat associated with resident");
        }
        com.apartmentledger.auth.entity.Flat flat = flatRepository.findById(principal.flatId())
                .filter(f -> principal.societyId().equals(f.getSocietyId()))
                .orElseThrow(() -> new ResourceNotFoundException("Flat not found"));
        String label = (flat.getBlock() == null || flat.getBlock().isBlank() ? "" : flat.getBlock().trim() + "-")
                + flat.getFlatNumber();
        String society = societyRepository.findById(principal.societyId())
                .map(com.apartmentledger.auth.entity.Society::getName).orElse("");
        byte[] pdf = reportPdfService.flatLedger(society, label,
                ledgerService.getFlatLedger(principal.societyId(), principal.flatId()));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDispositionFormData("attachment", "statement_" + label.replaceAll("[^A-Za-z0-9-]", "_") + ".pdf");
        return ResponseEntity.ok().headers(headers).body(pdf);
    }

    @GetMapping("/advance")
    public ResponseEntity<AdvanceBalanceResponse> getMyAdvance(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        if (principal.flatId() == null) {
            throw new BadRequestException("No flat associated with resident");
        }
        return ResponseEntity.ok(new AdvanceBalanceResponse(
                advanceService.balance(principal.societyId(), principal.flatId())));
    }

    @GetMapping("/payments")
    public ResponseEntity<List<Payment>> getMyPayments(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        if (principal.flatId() == null) {
            throw new BadRequestException("No flat associated with resident");
        }
        return ResponseEntity.ok(paymentRepository.findByFlatIdOrderByPaymentDateDesc(principal.flatId()));
    }

    /** B2: the society's UPI ID and bank account. With billId, also what is left to pay and a upi:// link. */
    @GetMapping("/payment-details")
    public ResponseEntity<com.apartmentledger.accounting.dto.ResidentPaymentDetailsResponse> getPaymentDetails(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @RequestParam(required = false) UUID billId) {
        return ResponseEntity.ok(paymentDetailsService.forResident(principal.societyId(), principal.flatId(), billId));
    }

    /** B2: the resident paid outside the app and gives the UTR, for one or more bills. The committee then confirms it. */
    @PostMapping("/payments/submit")
    public ResponseEntity<com.apartmentledger.accounting.dto.SubmittedPaymentDto> submitPayment(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @RequestBody com.apartmentledger.accounting.dto.SubmitPaymentRequest request) {
        return ResponseEntity.ok(submittedPaymentService.submit(
                principal.societyId(), principal.flatId(), principal.userId(), request));
    }

    @GetMapping(value = "/payments/{id}/receipt", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> getMyPaymentReceipt(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @PathVariable UUID id) {
        Payment payment = paymentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found"));
        if (!payment.getSocietyId().equals(principal.societyId())
                || principal.flatId() == null
                || !payment.getFlatId().equals(principal.flatId())) {
            throw new ForbiddenException("Payment does not belong to your flat");
        }
        PdfReceiptService.requireConfirmed(payment);
        Bill bill = billRepository.findById(payment.getBillId()).orElse(null);
        byte[] pdf = pdfReceiptService.generateReceipt(payment, bill);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDispositionFormData("inline", "receipt-" + id + ".pdf");
        return ResponseEntity.ok().headers(headers).body(pdf);
    }
}
