package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.RecordPaymentRequest;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.ZonedDateTime;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final BillRepository billRepository;
    private final LedgerService ledgerService;
    private final com.apartmentledger.auth.repository.ResidentRepository residentRepository;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;

    @Transactional
    public Payment recordOfflinePayment(RecordPaymentRequest request, UUID adminId) {
        Bill bill = billRepository.findById(request.getBillId())
                .orElseThrow(() -> new RuntimeException("Bill not found"));

        if (!bill.getSocietyId().equals(request.getSocietyId())) {
            throw new RuntimeException("Bill does not belong to this society");
        }

        Payment payment = new Payment();
        payment.setSocietyId(request.getSocietyId());
        payment.setBillId(bill.getId());
        payment.setFlatId(bill.getFlatId());
        payment.setAptCode(bill.getAptCode());
        payment.setAmountPaise(request.getAmountPaise());
        payment.setPaymentMethod(request.getPaymentMethod());
        payment.setPaymentDate(request.getPaymentDate());
        payment.setReferenceId(request.getReferenceId());
        payment.setNotes(request.getNotes());
        payment.setStatus("CONFIRMED");
        payment.setRecordedBy(adminId);

        // Duplicate Check
        ZonedDateTime fiveMinsAgo = ZonedDateTime.now().minusMinutes(5);
        if (paymentRepository.existsByBillIdAndAmountPaiseAndCreatedAtAfter(bill.getId(), request.getAmountPaise(), fiveMinsAgo)) {
            payment.setStatus("FLAGGED");
            payment.setNotes((payment.getNotes() != null ? payment.getNotes() + " " : "") + "[FLAGGED as possible duplicate]");
            paymentRepository.save(payment);
            log.warn("Flagged duplicate payment for Bill {} Amount {}", bill.getId(), request.getAmountPaise());
            return payment;
        }

        Payment savedPayment = paymentRepository.save(payment);

        // Update Bill Status
        long newPaidAmount = bill.getAmountPaidPaise() + savedPayment.getAmountPaise();
        bill.setAmountPaidPaise(newPaidAmount);
        
        if (newPaidAmount >= bill.getTotalPaise()) {
            bill.setStatus("PAID");
        } else {
            bill.setStatus("PARTIALLY_PAID");
        }
        billRepository.save(bill);

        // Record the paired ledger entries for the payment: CREDIT bank (cash now
        // held) and DEBIT accounts receivable (clearing what the flat owed). Only the
        // CREDIT side was recorded before, which — combined with the unpaired bill
        // entry — left the trial balance permanently unbalanced.
        ledgerService.recordEntry(
                savedPayment.getSocietyId(),
                savedPayment.getFlatId(),
                savedPayment.getAptCode(),
                "BANK",
                "CREDIT",
                savedPayment.getAmountPaise(),
                "Payment received via " + savedPayment.getPaymentMethod() + (savedPayment.getReferenceId() != null ? " Ref: " + savedPayment.getReferenceId() : ""),
                "PAYMENT",
                savedPayment.getId(),
                adminId
        );
        ledgerService.recordEntry(
                savedPayment.getSocietyId(),
                savedPayment.getFlatId(),
                savedPayment.getAptCode(),
                "ACCOUNTS_RECEIVABLE",
                "DEBIT",
                savedPayment.getAmountPaise(),
                "Payment received via " + savedPayment.getPaymentMethod() + (savedPayment.getReferenceId() != null ? " Ref: " + savedPayment.getReferenceId() : ""),
                "PAYMENT",
                savedPayment.getId(),
                adminId
        );

        residentRepository.findByFlatId(savedPayment.getFlatId()).stream().findFirst().ifPresent(resident -> {
            eventPublisher.publishEvent(new com.apartmentledger.accounting.event.PaymentReceivedEvent(
                    savedPayment.getSocietyId(),
                    resident.getId(),
                    resident.getEmail(),
                    savedPayment.getAptCode(),
                    savedPayment.getAmountPaise(),
                    savedPayment.getReferenceId(),
                    savedPayment.getId()
            ));
        });

        return savedPayment;
    }
    @Transactional
    public Payment recordPayment(UUID billId, java.math.BigDecimal amount, String method, String refId, java.time.LocalDate date,
                                  String rzpOrderId, String rzpPaymentId) {
        Bill bill = billRepository.findById(billId).orElseThrow(() -> new RuntimeException("Bill not found"));
        Payment payment = new Payment();
        payment.setSocietyId(bill.getSocietyId());
        payment.setBillId(bill.getId());
        payment.setFlatId(bill.getFlatId());
        payment.setAptCode(bill.getAptCode());
        payment.setAmountPaise(amount.longValue());
        payment.setPaymentMethod(method);
        payment.setPaymentDate(date);
        payment.setReferenceId(refId);
        payment.setRazorpayOrderId(rzpOrderId);
        payment.setRazorpayPaymentId(rzpPaymentId);
        payment.setStatus("CONFIRMED");
        // No admin id for webhook
        Payment savedPayment = paymentRepository.save(payment);
        
        long newPaidAmount = bill.getAmountPaidPaise() + savedPayment.getAmountPaise();
        bill.setAmountPaidPaise(newPaidAmount);
        if (newPaidAmount >= bill.getTotalPaise()) bill.setStatus("PAID");
        else bill.setStatus("PARTIALLY_PAID");
        billRepository.save(bill);
        
        // Paired entries — see recordOfflinePayment() above for why both sides matter.
        ledgerService.recordEntry(savedPayment.getSocietyId(), savedPayment.getFlatId(), savedPayment.getAptCode(), "BANK", "CREDIT", savedPayment.getAmountPaise(), "Online Payment Ref: " + refId, "PAYMENT", savedPayment.getId(), null);
        ledgerService.recordEntry(savedPayment.getSocietyId(), savedPayment.getFlatId(), savedPayment.getAptCode(), "ACCOUNTS_RECEIVABLE", "DEBIT", savedPayment.getAmountPaise(), "Online Payment Ref: " + refId, "PAYMENT", savedPayment.getId(), null);
        return savedPayment;
    }
}
