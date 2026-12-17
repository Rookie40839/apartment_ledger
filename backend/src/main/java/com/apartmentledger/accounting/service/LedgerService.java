package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.BalanceSheetResponse;
import com.apartmentledger.accounting.dto.FlatLedgerEntryDto;
import com.apartmentledger.accounting.dto.ProfitAndLossResponse;
import com.apartmentledger.accounting.dto.TrialBalanceResponse;
import com.apartmentledger.accounting.entity.LedgerEntry;
import com.apartmentledger.accounting.repository.LedgerEntryRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.common.exception.BadRequestException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class LedgerService {

    private static final Set<String> INCOME_ACCOUNTS = Set.of("MAINTENANCE_INCOME", "LATE_FEE", "SPECIAL_CHARGE");

    private final LedgerEntryRepository ledgerEntryRepository;

    @Transactional
    public LedgerEntry recordEntry(UUID societyId, UUID flatId, String aptCode, String accountType,
            String entryType, Long amountPaise, String description,
            String referenceType, UUID referenceId, UUID createdBy) {
        return recordEntry(societyId, flatId, aptCode, accountType, entryType, amountPaise, description,
                referenceType, referenceId, createdBy, null);
    }

    /** As above, also stamping the Razorpay payment the entry came from (online advances). */
    @Transactional
    public LedgerEntry recordEntry(UUID societyId, UUID flatId, String aptCode, String accountType,
            String entryType, Long amountPaise, String description,
            String referenceType, UUID referenceId, UUID createdBy, String razorpayPaymentId) {
        if (amountPaise <= 0) {
            throw new BadRequestException("Ledger entry amount must be greater than zero");
        }

        LedgerEntry entry = new LedgerEntry();
        entry.setSocietyId(societyId);
        entry.setFlatId(flatId);
        entry.setAptCode(aptCode);
        entry.setAccountType(accountType);
        entry.setEntryType(entryType);
        entry.setAmountPaise(amountPaise);
        entry.setDescription(description);
        entry.setReferenceType(referenceType);
        entry.setReferenceId(referenceId);
        entry.setCreatedBy(createdBy);
        entry.setRazorpayPaymentId(razorpayPaymentId);

        return ledgerEntryRepository.save(entry);
    }

    @Transactional(readOnly = true)
    public TrialBalanceResponse generateTrialBalance(UUID societyId) {
        List<LedgerEntry> allEntries = ledgerEntryRepository.findBySocietyIdOrderByCreatedAtDesc(societyId);

        Map<String, Long> balances = new HashMap<>();
        long totalDebits = 0;
        long totalCredits = 0;

        for (LedgerEntry entry : allEntries) {
            long currentBal = balances.getOrDefault(entry.getAccountType(), 0L);
            if ("DEBIT".equals(entry.getEntryType())) {
                balances.put(entry.getAccountType(), currentBal + entry.getAmountPaise());
                totalDebits += entry.getAmountPaise();
            } else if ("CREDIT".equals(entry.getEntryType())) {
                balances.put(entry.getAccountType(), currentBal - entry.getAmountPaise());
                totalCredits += entry.getAmountPaise();
            }
        }

        TrialBalanceResponse response = new TrialBalanceResponse();
        response.setSocietyId(societyId);
        response.setAccountBalancesPaise(balances);
        response.setTotalDebits(totalDebits);
        response.setTotalCredits(totalCredits);
        return response;
    }

    @Transactional(readOnly = true)
    public List<FlatLedgerEntryDto> getFlatLedger(UUID societyId, UUID flatId) {
        List<LedgerEntry> entries = ledgerEntryRepository
                .findBySocietyIdAndFlatIdAndAccountTypeOrderByCreatedAtAsc(societyId, flatId, "ACCOUNTS_RECEIVABLE");
        long advanceBalance = AdvanceService.sum(ledgerEntryRepository
                .findBySocietyIdAndFlatIdAndAccountTypeOrderByCreatedAtAsc(societyId, flatId, AdvanceService.ACCOUNT));
        List<FlatLedgerEntryDto> result = new ArrayList<>(entries.size());
        long running = 0L;
        for (LedgerEntry entry : entries) {
            long debit = "DEBIT".equals(entry.getEntryType()) ? entry.getAmountPaise() : 0L;
            long credit = "CREDIT".equals(entry.getEntryType()) ? entry.getAmountPaise() : 0L;
            running += debit - credit;
            result.add(new FlatLedgerEntryDto(
                    entry.getId(),
                    entry.getCreatedAt(),
                    entry.getDescription(),
                    entry.getReferenceType(),
                    entry.getReferenceId(),
                    debit,
                    credit,
                    running,
                    advanceBalance
            ));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public ProfitAndLossResponse getProfitAndLoss(UUID societyId, LocalDate from, LocalDate to) {
        // Day boundaries in the society's time zone (IST), not UTC.
        ZonedDateTime fromDt = from.atStartOfDay(AppTime.ZONE);
        ZonedDateTime toDt = to.plusDays(1).atStartOfDay(AppTime.ZONE).minusNanos(1);
        List<LedgerEntry> entries = ledgerEntryRepository
                .findBySocietyIdAndCreatedAtBetweenOrderByCreatedAtAsc(societyId, fromDt, toDt);

        Map<String, Long> income = new LinkedHashMap<>();
        Map<String, Long> expense = new LinkedHashMap<>();
        long totalIncome = 0L;
        long totalExpense = 0L;

        for (LedgerEntry entry : entries) {
            String acct = entry.getAccountType();
            if (INCOME_ACCOUNTS.contains(acct)) {
                long delta = "CREDIT".equals(entry.getEntryType()) ? entry.getAmountPaise() : -entry.getAmountPaise();
                income.merge(acct, delta, Long::sum);
                totalIncome += delta;
            } else if ("EXPENSE".equals(acct) || LedgerAccounts.WRITE_OFF.equals(acct)) {
                long delta = "DEBIT".equals(entry.getEntryType()) ? entry.getAmountPaise() : -entry.getAmountPaise();
                expense.merge(acct, delta, Long::sum);
                totalExpense += delta;
            }
        }

        return new ProfitAndLossResponse(
                from,
                to,
                totalIncome,
                totalExpense,
                totalIncome - totalExpense,
                income,
                expense
        );
    }

    @Transactional(readOnly = true)
    public BalanceSheetResponse getBalanceSheet(UUID societyId) {
        TrialBalanceResponse tb = generateTrialBalance(societyId);
        Map<String, Long> raw = tb.getAccountBalancesPaise();

        Map<String, Long> assets = new LinkedHashMap<>();
        long bank = raw.getOrDefault("BANK", 0L);
        long ar = raw.getOrDefault("ACCOUNTS_RECEIVABLE", 0L);
        assets.put("BANK", bank);
        assets.put("ACCOUNTS_RECEIVABLE", ar);
        long totalAssets = bank + ar;

        Map<String, Long> equity = new LinkedHashMap<>();
        long maintenanceIncome = -raw.getOrDefault("MAINTENANCE_INCOME", 0L);
        long lateFeeIncome = -raw.getOrDefault("LATE_FEE", 0L);
        long specialCharge = -raw.getOrDefault("SPECIAL_CHARGE", 0L);
        long expenses = raw.getOrDefault("EXPENSE", 0L) + raw.getOrDefault(LedgerAccounts.WRITE_OFF, 0L);
        long manual = -raw.getOrDefault("MANUAL", 0L);
        long retainedSurplus = maintenanceIncome + lateFeeIncome + specialCharge - expenses + manual;
        equity.put("RETAINED_SURPLUS", retainedSurplus);

        // Liabilities: RESIDENT_ADVANCE has a credit (negative raw) balance; show it positive.
        Map<String, Long> liabilities = new LinkedHashMap<>();
        long residentAdvance = -raw.getOrDefault(AdvanceService.ACCOUNT, 0L);
        liabilities.put(AdvanceService.ACCOUNT, residentAdvance);
        long totalLiabilities = residentAdvance;

        // The app renders this combined map as "Liabilities and equity".
        Map<String, Long> liabilitiesAndEquity = new LinkedHashMap<>(liabilities);
        liabilitiesAndEquity.putAll(equity);

        return new BalanceSheetResponse(
                totalAssets,
                totalLiabilities + retainedSurplus,
                totalAssets == totalLiabilities + retainedSurplus,
                assets,
                liabilitiesAndEquity,
                totalLiabilities,
                liabilities
        );
    }
}
