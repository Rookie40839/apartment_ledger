package com.apartmentledger.accounting.controller;

import com.apartmentledger.accounting.dto.AdvanceBalanceResponse;
import com.apartmentledger.accounting.dto.FlatLedgerEntryDto;
import com.apartmentledger.accounting.service.AdvanceService;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.entity.PaymentOrder;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.PaymentOrderRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.accounting.dto.RazorpayOrderRequest;
import com.apartmentledger.accounting.dto.RazorpayOrderResponse;
import com.apartmentledger.accounting.service.LedgerService;
import com.apartmentledger.accounting.service.PdfReceiptService;
import com.apartmentledger.accounting.service.RazorpayService;
import org.springframework.http.HttpHeaders;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.common.exception.ForbiddenException;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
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
    private final PaymentOrderRepository paymentOrderRepository;
    private final PaymentRepository paymentRepository;
    private final ResidentRepository residentRepository;
    private final RazorpayService razorpayService;
    private final LedgerService ledgerService;
    private final AdvanceService advanceService;
    private final PdfReceiptService pdfReceiptService;
    private final com.apartmentledger.accounting.service.ReportPdfService reportPdfService;
    private final com.apartmentledger.auth.repository.FlatRepository flatRepository;
    private final com.apartmentledger.auth.repository.SocietyRepository societyRepository;
    
    @Value("${app.razorpay.key-id}")
    private String razorpayKeyId;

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
        Bill bill = billRepository.findById(payment.getBillId()).orElse(null);
        byte[] pdf = pdfReceiptService.generateReceipt(payment, bill);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDispositionFormData("inline", "receipt-" + id + ".pdf");
        return ResponseEntity.ok().headers(headers).body(pdf);
    }

    @PostMapping("/payments/create-order")
    public ResponseEntity<RazorpayOrderResponse> createPaymentOrder(
            @Valid @RequestBody RazorpayOrderRequest request,
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal) {

        // Verify the bill actually belongs to this resident's flat before creating a
        // payment order for it. Previously this check was skipped entirely, meaning
        // any authenticated resident could create a valid Razorpay order for ANY
        // bill in the system just by supplying its billId.
        Resident resident = residentRepository.findById(principal.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Resident not found"));

        Bill bill = billRepository.findById(request.getBillId())
                .orElseThrow(() -> new ResourceNotFoundException("Bill not found"));

        if (!bill.getFlatId().equals(resident.getFlatId())
                || !bill.getSocietyId().equals(principal.societyId())) {
            throw new ForbiddenException("Bill does not belong to your flat and society");
        }

        if ("VOID".equals(bill.getStatus())
                || "CANCELLED".equals(bill.getStatus())
                || "PAID".equals(bill.getStatus())) {
            throw new BadRequestException("Bill is not payable (status: " + bill.getStatus() + ")");
        }

        long amountPaise = bill.getTotalPaise() - bill.getAmountPaidPaise();
        if (amountPaise <= 0) {
            throw new BadRequestException("Bill is already paid");
        }

        String orderId = paymentOrderRepository
                .findFirstByBillIdAndStatusOrderByCreatedAtDesc(bill.getId(), "CREATED")
                .filter(existing -> existing.getAmountPaise().equals(amountPaise))
                .map(PaymentOrder::getRazorpayOrderId)
                .orElseGet(() -> {
                    String newOrderId = razorpayService.createOrder(
                            java.math.BigDecimal.valueOf(amountPaise),
                            bill.getId().toString(),
                            bill.getId(),
                            bill.getSocietyId()
                    );
                    PaymentOrder order = new PaymentOrder();
                    order.setRazorpayOrderId(newOrderId);
                    order.setBillId(bill.getId());
                    order.setSocietyId(bill.getSocietyId());
                    order.setFlatId(bill.getFlatId());
                    order.setAmountPaise(amountPaise);
                    order.setStatus("CREATED");
                    paymentOrderRepository.save(order);
                    return newOrderId;
                });

        RazorpayOrderResponse response = new RazorpayOrderResponse(
                orderId,
                razorpayKeyId,
                "INR",
                amountPaise,
                "Apartment Ledger",
                "Maintenance Payment for Bill " + bill.getId(),
                resident.getFullName(),
                resident.getEmail(),
                resident.getMobile()
        );
        
        return ResponseEntity.ok(response);
    }
}
