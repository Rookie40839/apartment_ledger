package com.apartmentledger.accounting.service;

import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.accounting.dto.GenerateBillsRequest;
import com.apartmentledger.accounting.dto.GenerateBillsResponse;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.BillingConfig;
import com.apartmentledger.accounting.entity.FlatBillingConfig;
import com.apartmentledger.accounting.entity.LateFeeWaiver;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.BillingConfigRepository;
import com.apartmentledger.accounting.repository.FlatBillingConfigRepository;
import com.apartmentledger.accounting.repository.LateFeeWaiverRepository;
import com.apartmentledger.auth.entity.Flat;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.common.exception.BadRequestException;
import java.time.ZonedDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class BillingService {

    /** A bill made after its own due date gets no late fee for this long. */
    static final int PAST_DUE_GRACE_DAYS = 30;
    /** bills.apt_code is VARCHAR(12). */
    private static final int APT_CODE_LENGTH = 12;

    private final BillRepository billRepository;
    private final BillingConfigRepository billingConfigRepository;
    private final FlatBillingConfigRepository flatBillingConfigRepository;
    private final FlatRepository flatRepository;
    private final ResidentRepository residentRepository;
    private final LedgerService ledgerService;
    private final AdvanceService advanceService;
    private final LateFeeWaiverRepository lateFeeWaiverRepository;
    private final PaymentDetailsService paymentDetailsService;
    private final com.apartmentledger.accounting.repository.PaymentRepository paymentRepository;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;

    @Auditable(module = "ACCOUNTING", action = "GENERATE_BILLS")
    @Transactional
    public GenerateBillsResponse generateBills(GenerateBillsRequest request, UUID adminId) {
        paymentDetailsService.requireConfigured(request.getSocietyId());
        BillingConfig config = billingConfigRepository.findBySocietyId(request.getSocietyId())
                .orElseThrow(() -> new com.apartmentledger.common.exception.BadRequestException(
                        "Billing config is not set for this society. Configure it in settings before generating bills."));

        // One bill per calendar month: normalise so sending the 15th cannot bypass the duplicate check.
        if (request.getBillingMonth() == null) {
            throw new BadRequestException("billingMonth is required");
        }
        request.setBillingMonth(request.getBillingMonth().withDayOfMonth(1));

        if (request.getBillingMonth().isBefore(BillingMonths.earliest()) || request.getBillingMonth().isAfter(BillingMonths.latest())) {
            throw new BadRequestException("Choose a month from " + BillingMonths.label(BillingMonths.earliest()) + " to "
                    + BillingMonths.label(BillingMonths.latest()));
        }

        List<Flat> flats = flatRepository.findBySocietyId(request.getSocietyId());
        
        LocalDate dueDate = request.getBillingMonth().withDayOfMonth(
            Math.min(config.getDueDayOfMonth(), request.getBillingMonth().lengthOfMonth())
        );

        LocalDate today = com.apartmentledger.common.AppTime.today();
        boolean pastDue = dueDate.isBefore(today);
        if (pastDue && !request.isConfirmPastDue()) {
            throw new BadRequestException("The due date for " + BillingMonths.label(request.getBillingMonth())
                    + " has already passed, so these bills would be overdue at once. Confirm to make them anyway; "
                    + "no late fee is added for " + PAST_DUE_GRACE_DAYS + " days.", BadRequestException.BILLS_PAST_DUE);
        }

        List<Bill> created = new java.util.ArrayList<>();
        List<GenerateBillsResponse.SkippedFlat> skipped = new java.util.ArrayList<>();
        for (Flat flat : flats) {
            Optional<Bill> existing = billRepository.findByFlatIdAndBillingMonthAndBillTypeAndStatusNot(
                flat.getId(), request.getBillingMonth(), "MAINTENANCE", "VOID"
            );

            if (existing.isPresent()) {
                skipped.add(new GenerateBillsResponse.SkippedFlat(flat.getId(),
                        flat.getBlock() == null || flat.getBlock().isBlank() ? flat.getFlatNumber() : flat.getBlock() + "-" + flat.getFlatNumber(),
                        existing.get().getId()));
                continue;
            }

            long amount = flatBillingConfigRepository
                    .findFirstByFlatIdAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(flat.getId(), request.getBillingMonth())
                    .map(FlatBillingConfig::getCustomAmountPaise) // empty when the row ends the flat's own amount
                    .orElse(config.getDefaultMaintenancePaise());

            List<Resident> activeResidents = residentRepository.findByFlatIdAndStatus(flat.getId(), "ACTIVE");
            String aptCode = aptCodeFor(flat, activeResidents);

            Bill bill = new Bill();
            bill.setSocietyId(request.getSocietyId());
            bill.setFlatId(flat.getId());
            bill.setAptCode(aptCode);
            bill.setBillingMonth(request.getBillingMonth());
            bill.setBaseAmountPaise(amount);
            bill.setTotalPaise(amount);
            bill.setDueDate(dueDate);
            if (pastDue) {
                bill.setLateFeeFrom(today.plusDays(PAST_DUE_GRACE_DAYS));
            }
            bill.setDescription(request.getDescription());
            bill.setCreatedBy(adminId);

            Bill savedBill = billRepository.save(bill);

            // Double-entry pair for the bill: DEBIT accounts receivable (amount the
            // flat now owes the society) and CREDIT the income account (revenue
            // recognized).
            ledgerService.recordEntry(
                request.getSocietyId(),
                flat.getId(),
                aptCode,
                "ACCOUNTS_RECEIVABLE",
                "DEBIT",
                amount,
                "Maintenance bill for " + request.getBillingMonth().getMonth() + " " + request.getBillingMonth().getYear(),
                "BILL",
                savedBill.getId(),
                adminId
            );
            ledgerService.recordEntry(
                request.getSocietyId(),
                flat.getId(),
                aptCode,
                "MAINTENANCE_INCOME",
                "CREDIT",
                amount,
                "Maintenance bill for " + request.getBillingMonth().getMonth() + " " + request.getBillingMonth().getYear(),
                "BILL",
                savedBill.getId(),
                adminId
            );

            // Spend any credit the flat already holds against the new bill.
            advanceService.applyAdvanceToBill(request.getSocietyId(), savedBill.getId(), adminId);

            activeResidents.forEach(resident -> {
                eventPublisher.publishEvent(new com.apartmentledger.accounting.event.BillGeneratedEvent(
                    request.getSocietyId(),
                    resident.getId(),
                    resident.getEmail(),
                    aptCode,
                    savedBill.getTotalPaise(),
                    request.getBillingMonth().toString(),
                    savedBill.getId(),
                    "MAINTENANCE",
                    savedBill.getDescription()
                ));
            });

            created.add(savedBill);
        }

        return new GenerateBillsResponse(created.size(), skipped.size(), created, skipped);
    }

    /** The residents' apartment code. A flat nobody has joined yet is billed under its own label, so its bills can be told apart. */
    private String aptCodeFor(Flat flat, List<Resident> activeResidents) {
        return activeResidents.stream().map(Resident::getAptCode).findFirst()
                .or(() -> residentRepository.findByFlatId(flat.getId()).stream().map(Resident::getAptCode).findFirst())
                .orElseGet(() -> flat.label().substring(0, Math.min(flat.label().length(), APT_CODE_LENGTH)));
    }

    /**
     * MB-004: a one-off charge to one flat, as its own bill (bill_type SPECIAL_CHARGE):
     * Dr ACCOUNTS_RECEIVABLE / Cr SPECIAL_CHARGE. Like a maintenance bill, any credit the flat
     * holds is spent on it, and its active residents are told.
     */
    @com.apartmentledger.common.audit.Auditable(module = "ACCOUNTING", action = "CREATE_SPECIAL_CHARGE")
    @Transactional
    public Bill createSpecialCharge(UUID societyId, com.apartmentledger.accounting.dto.SpecialChargeRequest request, UUID adminId) {
        paymentDetailsService.requireConfigured(societyId);
        Flat flat = flatRepository.findById(request.flatId())
                .filter(f -> societyId.equals(f.getSocietyId()))
                .orElseThrow(() -> new ResourceNotFoundException("Flat not found"));
        if (request.dueDate().isBefore(com.apartmentledger.common.AppTime.today())) {
            throw new BadRequestException("The due date cannot be in the past");
        }
        String title = request.title().trim();
        List<Resident> activeResidents = residentRepository.findByFlatIdAndStatus(flat.getId(), "ACTIVE");
        String aptCode = aptCodeFor(flat, activeResidents);

        Bill bill = new Bill();
        bill.setSocietyId(societyId);
        bill.setFlatId(flat.getId());
        bill.setAptCode(aptCode);
        bill.setBillType("SPECIAL_CHARGE");
        bill.setBillingMonth(request.dueDate().withDayOfMonth(1));
        bill.setBaseAmountPaise(request.amountPaise());
        bill.setTotalPaise(request.amountPaise());
        bill.setDueDate(request.dueDate());
        bill.setDescription(title);
        bill.setCreatedBy(adminId);
        Bill saved = billRepository.save(bill);

        String entry = "Special charge: " + title;
        ledgerService.recordEntry(societyId, flat.getId(), aptCode, "ACCOUNTS_RECEIVABLE", "DEBIT",
                request.amountPaise(), entry, "BILL", saved.getId(), adminId);
        ledgerService.recordEntry(societyId, flat.getId(), aptCode, "SPECIAL_CHARGE", "CREDIT",
                request.amountPaise(), entry, "BILL", saved.getId(), adminId);

        advanceService.applyAdvanceToBill(societyId, saved.getId(), adminId);

        for (Resident resident : activeResidents) {
            eventPublisher.publishEvent(new com.apartmentledger.accounting.event.BillGeneratedEvent(
                    societyId, resident.getId(), resident.getEmail(), aptCode, saved.getTotalPaise(),
                    saved.getBillingMonth().toString(), saved.getId(), "SPECIAL_CHARGE", title));
        }
        return saved;
    }

    @Auditable(module = "ACCOUNTING", action = "VOID_BILL")
    @Transactional
    public void voidBill(UUID societyId, UUID billId, String voidReason, UUID adminId) {
        advanceService.lockWithOpenBills(billId); // credit this leaves pays the flat's other bills
        Bill bill = lockBill(billId);
        
        if (!bill.getSocietyId().equals(societyId)) {
            throw new BadRequestException("Bill does not belong to this society");
        }

        if ("VOID".equals(bill.getStatus())) {
            throw new BadRequestException("Bill is already voided");
        }
        if ("PAID".equals(bill.getStatus())) {
            throw new BadRequestException("Cannot void a paid bill. Create a reversal journal entry instead.");
        }
        refuseIfWrittenOff(bill);
        refuseWhileWaiting(bill);

        bill.setStatus("VOID");
        bill.setVoidReason(voidReason);
        bill.setVoidBy(adminId);
        bill.setVoidAt(ZonedDateTime.now());
        billRepository.save(bill);

        // Reverse the original ledger entries (exact opposite of how the bill was raised)
        boolean special = "SPECIAL_CHARGE".equals(bill.getBillType());
        String incomeAccount = special ? "SPECIAL_CHARGE" : "MAINTENANCE_INCOME";
        String what = special ? "special charge" : "maintenance bill";
        ledgerService.recordEntry(
                bill.getSocietyId(),
                bill.getFlatId(),
                bill.getAptCode(),
                "ACCOUNTS_RECEIVABLE",
                "CREDIT", // REVERSAL OF DEBIT
                bill.getBaseAmountPaise(),
                "Reversal of voided " + what + ". Reason: " + voidReason,
                "BILL_VOID",
                bill.getId(),
                adminId
        );
        ledgerService.recordEntry(
                bill.getSocietyId(),
                bill.getFlatId(),
                bill.getAptCode(),
                incomeAccount,
                "DEBIT", // REVERSAL OF CREDIT
                bill.getBaseAmountPaise(),
                "Reversal of voided " + what + ". Reason: " + voidReason,
                "BILL_VOID",
                bill.getId(),
                adminId
        );

        if (bill.getLateFeePaise() > 0) {
            ledgerService.recordEntry(
                    bill.getSocietyId(),
                    bill.getFlatId(),
                    bill.getAptCode(),
                    "ACCOUNTS_RECEIVABLE",
                    "CREDIT", // REVERSAL OF DEBIT
                    bill.getLateFeePaise(),
                    "Reversal of voided late fee. Reason: " + voidReason,
                    "BILL_VOID",
                    bill.getId(),
                    adminId
            );
            ledgerService.recordEntry(
                    bill.getSocietyId(),
                    bill.getFlatId(),
                    bill.getAptCode(),
                    "LATE_FEE",
                    "DEBIT", // REVERSAL OF CREDIT
                    bill.getLateFeePaise(),
                    "Reversal of voided late fee. Reason: " + voidReason,
                    "BILL_VOID",
                    bill.getId(),
                    adminId
            );
        }

        // Money already paid against the bill becomes credit for the flat. amountPaidPaise
        // stays on the bill as history.
        if (bill.getAmountPaidPaise() > 0) {
            advanceService.moveToAdvance(
                    bill.getSocietyId(),
                    bill.getFlatId(),
                    bill.getAptCode(),
                    bill.getAmountPaidPaise(),
                    "BILL_VOID",
                    bill.getId(),
                    "Payments on voided bill held as credit. Reason: " + voidReason,
                    adminId
            );
            advanceService.applyToOpenBills(bill.getSocietyId(), bill.getFlatId(), adminId);
        }
    }

    @Auditable(module = "ACCOUNTING", action = "WAIVE_LATE_FEE")
    @Transactional
    public void waiveLateFee(UUID societyId, UUID billId, String waiveReason, UUID adminId) {
        advanceService.lockWithOpenBills(billId); // credit this leaves pays the flat's other bills
        Bill bill = lockBill(billId);
        
        if (!bill.getSocietyId().equals(societyId)) {
            throw new BadRequestException("Bill does not belong to this society");
        }

        if (bill.getLateFeePaise() == 0) {
            throw new BadRequestException("Bill has no late fees to waive");
        }

        if ("VOID".equals(bill.getStatus())) {
            throw new BadRequestException("Cannot waive late fee for a voided bill");
        }
        refuseIfWrittenOff(bill);
        // F4: the rule stays; the message says what to do.
        if (paymentRepository.isWaiting(bill.getId())) {
            throw new com.apartmentledger.common.exception.ConflictException(WAIVE_WHILE_WAITING);
        }

        long oldLateFee = bill.getLateFeePaise();
        
        // We do not have lateFeeWaiveReason in Bill entity currently? Wait, I will add it.
        // I'll set lateFeePaise to 0. 
        bill.setLateFeePaise(0L);
        bill.setTotalPaise(bill.getBaseAmountPaise()); // Recalculate
        
        // Paid more than the reduced total (e.g. the bill was PAID including the fee): the
        // difference becomes credit for the flat, and the bill keeps only what it needed. The payments
        // rows keep the history.
        long overpaid = bill.getAmountPaidPaise() - bill.getTotalPaise();
        if (overpaid > 0) {
            bill.setAmountPaidPaise(bill.getTotalPaise());
        }
        if (bill.outstandingPaise() <= 0) {
            bill.setStatus("PAID");
        } else if (bill.getAmountPaidPaise() > 0) {
            bill.setStatus("PARTIALLY_PAID");
        }
        
        bill.setLateFeeWaiveReason(waiveReason);
        billRepository.save(bill);

        // Persist waiver record to late_fee_waivers table (BS-04)
        LateFeeWaiver waiver = new LateFeeWaiver();
        waiver.setSocietyId(bill.getSocietyId());
        waiver.setBillId(bill.getId());
        waiver.setAptCode(bill.getAptCode());
        waiver.setWaivedAmountPaise(oldLateFee);
        waiver.setReason(waiveReason);
        waiver.setWaivedBy(adminId);
        lateFeeWaiverRepository.save(waiver);

        // Reverse late fee in ledger (exact opposite of AccountingScheduler.processLateFees)
        ledgerService.recordEntry(
                bill.getSocietyId(),
                bill.getFlatId(),
                bill.getAptCode(),
                "ACCOUNTS_RECEIVABLE",
                "CREDIT",
                oldLateFee,
                "Waiver of late fee. Reason: " + waiveReason,
                "LATE_FEE_WAIVER",
                bill.getId(),
                adminId
        );
        ledgerService.recordEntry(
                bill.getSocietyId(),
                bill.getFlatId(),
                bill.getAptCode(),
                "LATE_FEE",
                "DEBIT",
                oldLateFee,
                "Waiver of late fee. Reason: " + waiveReason,
                "LATE_FEE_WAIVER",
                bill.getId(),
                adminId
        );

        if (overpaid > 0) {
            advanceService.moveToAdvance(
                    bill.getSocietyId(),
                    bill.getFlatId(),
                    bill.getAptCode(),
                    overpaid,
                    "LATE_FEE_WAIVER",
                    bill.getId(),
                    "Late fee waived after payment; overpayment held as credit. Reason: " + waiveReason,
                    adminId
            );
            advanceService.applyToOpenBills(bill.getSocietyId(), bill.getFlatId(), adminId);
        }
    }

    private Bill lockBill(UUID billId) {
        return billRepository.findByIdForUpdate(billId)
                .orElseThrow(() -> new ResourceNotFoundException("Bill not found"));
    }

    private static void refuseIfWrittenOff(Bill bill) {
        if (bill.getWrittenOffPaise() > 0) {
            throw new BadRequestException("Part or all of this bill is written off. Reverse the write-off first.");
        }
    }

    static final String WAIVE_WHILE_WAITING = "Confirm or reject the pending payment first, then waive the fee.";

    /** Changing the bill now could leave a payment that really arrived with nothing to pay. */
    private void refuseWhileWaiting(Bill bill) {
        if (paymentRepository.isWaiting(bill.getId())) {
            throw new com.apartmentledger.common.exception.ConflictException(
                    "A payment for this bill is waiting for confirmation. Confirm or reject it first.");
        }
    }
}
