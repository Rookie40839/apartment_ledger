package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.GenerateBillsRequest;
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
import java.util.stream.Collectors;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.common.exception.BadRequestException;
import java.time.ZonedDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class BillingService {

    private final BillRepository billRepository;
    private final BillingConfigRepository billingConfigRepository;
    private final FlatBillingConfigRepository flatBillingConfigRepository;
    private final FlatRepository flatRepository;
    private final ResidentRepository residentRepository;
    private final LedgerService ledgerService;
    private final LateFeeWaiverRepository lateFeeWaiverRepository;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;

    @Transactional
    public List<Bill> generateBills(GenerateBillsRequest request, UUID adminId) {
        BillingConfig config = billingConfigRepository.findBySocietyId(request.getSocietyId())
                .orElseGet(() -> {
                    BillingConfig newConfig = new BillingConfig();
                    newConfig.setSocietyId(request.getSocietyId());
                    newConfig.setDefaultMaintenancePaise(500000L); // Default ₹5000
                    newConfig.setDueDayOfMonth(10);
                    newConfig.setLateFeeType("FLAT");
                    newConfig.setLateFeeValuePaise(50000L); // ₹500
                    return billingConfigRepository.save(newConfig);
                });

        List<Flat> flats = flatRepository.findBySocietyId(request.getSocietyId());
        
        LocalDate dueDate = request.getBillingMonth().withDayOfMonth(
            Math.min(config.getDueDayOfMonth(), request.getBillingMonth().lengthOfMonth())
        );

        List<Bill> generatedBills = flats.stream().map(flat -> {
            Optional<Bill> existing = billRepository.findByFlatIdAndBillingMonthAndBillType(
                flat.getId(), request.getBillingMonth(), "MAINTENANCE"
            );
            
            if (existing.isPresent()) {
                return existing.get(); // Skip if already generated
            }

            long amount = config.getDefaultMaintenancePaise();
            Optional<FlatBillingConfig> flatConfig = flatBillingConfigRepository.findBySocietyIdAndFlatId(request.getSocietyId(), flat.getId());
            if (flatConfig.isPresent() && !flatConfig.get().getEffectiveFrom().isAfter(request.getBillingMonth())) {
                amount = flatConfig.get().getCustomAmountPaise();
            }

            String aptCode = residentRepository.findByFlatId(flat.getId()).stream()
                    .map(Resident::getAptCode).findFirst().orElse("UNASSIGNED");

            Bill bill = new Bill();
            bill.setSocietyId(request.getSocietyId());
            bill.setFlatId(flat.getId());
            bill.setAptCode(aptCode);
            bill.setBillingMonth(request.getBillingMonth());
            bill.setBaseAmountPaise(amount);
            bill.setTotalPaise(amount);
            bill.setDueDate(dueDate);
            bill.setDescription(request.getDescription());
            bill.setCreatedBy(adminId);

            Bill savedBill = billRepository.save(bill);

            // Double-entry pair for the bill: DEBIT the income account (amount now
            // owed) and CREDIT accounts receivable (amount the flat now owes the
            // society). Previously only the DEBIT side was recorded, so totalDebits
            // permanently outran totalCredits on the trial balance by the sum of every
            // bill ever issued — this pairing is what LD-001 requires.
            ledgerService.recordEntry(
                request.getSocietyId(),
                flat.getId(),
                aptCode,
                "MAINTENANCE_INCOME",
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
                "ACCOUNTS_RECEIVABLE",
                "CREDIT",
                amount,
                "Maintenance bill for " + request.getBillingMonth().getMonth() + " " + request.getBillingMonth().getYear(),
                "BILL",
                savedBill.getId(),
                adminId
            );

            residentRepository.findByFlatId(flat.getId()).stream().findFirst().ifPresent(resident -> {
                eventPublisher.publishEvent(new com.apartmentledger.accounting.event.BillGeneratedEvent(
                    request.getSocietyId(),
                    resident.getId(),
                    resident.getEmail(),
                    aptCode,
                    savedBill.getTotalPaise(),
                    request.getBillingMonth().toString(),
                    savedBill.getId()
                ));
            });

            return savedBill;
        }).collect(Collectors.toList());

        return generatedBills;
    }

    @Transactional
    public void voidBill(UUID societyId, UUID billId, String voidReason, UUID adminId) {
        Bill bill = billRepository.findById(billId)
                .orElseThrow(() -> new ResourceNotFoundException("Bill not found"));
        
        if (!bill.getSocietyId().equals(societyId)) {
            throw new BadRequestException("Bill does not belong to this society");
        }

        if ("VOID".equals(bill.getStatus())) {
            throw new BadRequestException("Bill is already voided");
        }
        if ("PAID".equals(bill.getStatus())) {
            throw new BadRequestException("Cannot void a paid bill. Create a reversal journal entry instead.");
        }

        bill.setStatus("VOID");
        bill.setVoidReason(voidReason);
        bill.setVoidBy(adminId);
        bill.setVoidAt(ZonedDateTime.now());
        billRepository.save(bill);

        // Reverse the original ledger entries (both sides — see generateBills() for
        // why the bill now records a paired DEBIT/CREDIT).
        ledgerService.recordEntry(
                bill.getSocietyId(),
                bill.getFlatId(),
                bill.getAptCode(),
                "MAINTENANCE_INCOME",
                "CREDIT", // REVERSAL OF DEBIT
                bill.getBaseAmountPaise(),
                "Reversal of voided maintenance bill",
                "BILL_VOID",
                bill.getId(),
                adminId
        );
        ledgerService.recordEntry(
                bill.getSocietyId(),
                bill.getFlatId(),
                bill.getAptCode(),
                "ACCOUNTS_RECEIVABLE",
                "DEBIT", // REVERSAL OF CREDIT
                bill.getBaseAmountPaise(),
                "Reversal of voided maintenance bill",
                "BILL_VOID",
                bill.getId(),
                adminId
        );

        if (bill.getLateFeePaise() > 0) {
            // NOTE: account type here is "LATE_FEE" to match the type AccountingScheduler
            // used when the fee was originally applied (was previously "LATE_FEE_INCOME",
            // a typo that meant this reversal never actually offset the original entry
            // in per-account balances).
            ledgerService.recordEntry(
                    bill.getSocietyId(),
                    bill.getFlatId(),
                    bill.getAptCode(),
                    "LATE_FEE",
                    "CREDIT", // REVERSAL OF DEBIT
                    bill.getLateFeePaise(),
                    "Reversal of voided late fee",
                    "BILL_VOID",
                    bill.getId(),
                adminId
            );
            ledgerService.recordEntry(
                    bill.getSocietyId(),
                    bill.getFlatId(),
                    bill.getAptCode(),
                    "ACCOUNTS_RECEIVABLE",
                    "DEBIT", // REVERSAL OF CREDIT
                    bill.getLateFeePaise(),
                    "Reversal of voided late fee",
                    "BILL_VOID",
                    bill.getId(),
                adminId
            );
        }
    }

    @Transactional
    public void waiveLateFee(UUID societyId, UUID billId, String waiveReason, UUID adminId) {
        Bill bill = billRepository.findById(billId)
                .orElseThrow(() -> new ResourceNotFoundException("Bill not found"));
        
        if (!bill.getSocietyId().equals(societyId)) {
            throw new BadRequestException("Bill does not belong to this society");
        }

        if (bill.getLateFeePaise() == 0) {
            throw new BadRequestException("Bill has no late fees to waive");
        }

        if ("VOID".equals(bill.getStatus())) {
            throw new BadRequestException("Cannot waive late fee for a voided bill");
        }

        long oldLateFee = bill.getLateFeePaise();
        
        // We do not have lateFeeWaiveReason in Bill entity currently? Wait, I will add it.
        // I'll set lateFeePaise to 0. 
        bill.setLateFeePaise(0L);
        bill.setTotalPaise(bill.getBaseAmountPaise()); // Recalculate
        
        if (bill.getAmountPaidPaise() >= bill.getTotalPaise()) {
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

        // Reverse late fee in ledger (both sides — see AccountingScheduler.processLateFees()
        // for the paired DEBIT/CREDIT recorded when the fee was originally applied).
        ledgerService.recordEntry(
                bill.getSocietyId(),
                bill.getFlatId(),
                bill.getAptCode(),
                "LATE_FEE",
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
                "ACCOUNTS_RECEIVABLE",
                "DEBIT",
                oldLateFee,
                "Waiver of late fee. Reason: " + waiveReason,
                "LATE_FEE_WAIVER",
                bill.getId(),
                adminId
        );
    }
}
