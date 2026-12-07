package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.RecordPaymentRequest;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.entity.PaymentOrder;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.PaymentOrderRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.common.exception.BadRequestException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final PaymentOrderRepository paymentOrderRepository;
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

        if ("VOID".equals(bill.getStatus()) || "CANCELLED".equals(bill.getStatus()) || "PAID".equals(bill.getStatus())) {
            throw new BadRequestException("Bill is not payable (status: " + bill.getStatus() + ")");
        }

        long outstanding = bill.getTotalPaise() - bill.getAmountPaidPaise();
        if (request.getAmountPaise() == null || request.getAmountPaise() <= 0 || request.getAmountPaise() > outstanding) {
            throw new BadRequestException("Payment amount must be > 0 and <= remaining outstanding (" + outstanding + ")");
        }

        if (request.getPaymentDate() == null || request.getPaymentDate().isAfter(LocalDate.now())) {
            throw new BadRequestException("Payment date cannot be in the future");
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

        // Record the paired ledger entries for the payment: DEBIT bank (cash now
        // held) and CREDIT accounts receivable (clearing what the flat owed).
        ledgerService.recordEntry(
                savedPayment.getSocietyId(),
                savedPayment.getFlatId(),
                savedPayment.getAptCode(),
                "BANK",
                "DEBIT",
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
                "CREDIT",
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

        if ("VOID".equals(bill.getStatus()) || "CANCELLED".equals(bill.getStatus()) || "PAID".equals(bill.getStatus())) {
            throw new BadRequestException("Bill is not payable (status: " + bill.getStatus() + ")");
        }

        long amountPaise = amount.longValue();
        long outstanding = bill.getTotalPaise() - bill.getAmountPaidPaise();
        if (amountPaise <= 0 || amountPaise > outstanding) {
            throw new BadRequestException("Payment amount exceeds remaining outstanding (" + outstanding + ")");
        }

        Payment payment = new Payment();
        payment.setSocietyId(bill.getSocietyId());
        payment.setBillId(bill.getId());
        payment.setFlatId(bill.getFlatId());
        payment.setAptCode(bill.getAptCode());
        payment.setAmountPaise(amountPaise);
        payment.setPaymentMethod(method);
        payment.setPaymentDate(date);
        payment.setReferenceId(refId);
        payment.setRazorpayOrderId(rzpOrderId);
        payment.setRazorpayPaymentId(rzpPaymentId);
        payment.setStatus("CONFIRMED");
        // No admin id for webhook
        Payment savedPayment = paymentRepository.saveAndFlush(payment);

        long newPaidAmount = bill.getAmountPaidPaise() + savedPayment.getAmountPaise();
        bill.setAmountPaidPaise(newPaidAmount);
        if (newPaidAmount >= bill.getTotalPaise()) bill.setStatus("PAID");
        else bill.setStatus("PARTIALLY_PAID");
        billRepository.save(bill);

        if (rzpOrderId != null) {
            paymentOrderRepository.findByRazorpayOrderId(rzpOrderId).ifPresent(order -> {
                order.setStatus("PAID");
                paymentOrderRepository.save(order);
            });
        }

        // Paired entries: Dr BANK / Cr ACCOUNTS_RECEIVABLE
        ledgerService.recordEntry(savedPayment.getSocietyId(), savedPayment.getFlatId(), savedPayment.getAptCode(), "BANK", "DEBIT", savedPayment.getAmountPaise(), "Online Payment Ref: " + refId, "PAYMENT", savedPayment.getId(), null);
        ledgerService.recordEntry(savedPayment.getSocietyId(), savedPayment.getFlatId(), savedPayment.getAptCode(), "ACCOUNTS_RECEIVABLE", "CREDIT", savedPayment.getAmountPaise(), "Online Payment Ref: " + refId, "PAYMENT", savedPayment.getId(), null);
        return savedPayment;
    }
}
