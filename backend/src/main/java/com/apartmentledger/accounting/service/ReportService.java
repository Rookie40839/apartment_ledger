package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.DefaulterReportResponse;
import com.apartmentledger.accounting.dto.CollectionReportResponse;
import com.apartmentledger.accounting.dto.ExpenseReportResponse;
import com.apartmentledger.accounting.dto.PaymentActor;
import com.apartmentledger.accounting.entity.Expense;
import com.apartmentledger.accounting.entity.ExpenseCategory;
import com.apartmentledger.accounting.repository.ExpenseCategoryRepository;
import com.apartmentledger.accounting.repository.ExpenseRepository;
import com.apartmentledger.auth.entity.Flat;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.entity.LedgerEntry;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.LedgerEntryRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.common.AppTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReportService {

    private final BillRepository billRepository;
    private final PaymentRepository paymentRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final PaymentAuditTrail auditTrail;
    private final FlatRepository flatRepository;
    private final ExpenseRepository expenseRepository;
    private final ExpenseCategoryRepository expenseCategoryRepository;

    /**
     * RP-007: the flats a block/flat filter allows, or null when there is no filter. The flat and
     * the block must be in the caller's society (404 otherwise). With both, only that flat, and
     * only if it is in that block.
     */
    Set<UUID> flatScope(UUID societyId, String block, UUID flatId) {
        boolean byBlock = block != null && !block.isBlank();
        if (!byBlock && flatId == null) {
            return null;
        }
        List<Flat> flats = flatRepository.findBySocietyId(societyId);
        if (byBlock) {
            String wanted = block.trim();
            flats = flats.stream().filter(f -> f.getBlock() != null && f.getBlock().trim().equalsIgnoreCase(wanted)).toList();
            if (flats.isEmpty()) {
                throw new ResourceNotFoundException("Block not found");
            }
        }
        if (flatId != null) {
            boolean inSociety = flatRepository.findById(flatId).map(f -> societyId.equals(f.getSocietyId())).orElse(false);
            if (!inSociety) {
                throw new ResourceNotFoundException("Flat not found");
            }
            flats = flats.stream().filter(f -> f.getId().equals(flatId)).toList();
        }
        return flats.stream().map(Flat::getId).collect(Collectors.toSet());
    }

    /** "Block A", "Flat 101" or "Block A, flat 101" for a report heading; null without a filter. */
    public String scopeLabel(UUID societyId, String block, UUID flatId) {
        String flat = flatId == null ? null : flatRepository.findById(flatId)
                .filter(f -> societyId.equals(f.getSocietyId()))
                .map(Flat::getFlatNumber).orElse(null);
        boolean byBlock = block != null && !block.isBlank();
        if (byBlock && flat != null) {
            return "Block " + block.trim() + ", flat " + flat;
        }
        if (byBlock) {
            return "Block " + block.trim();
        }
        return flat == null ? null : "Flat " + flat;
    }

    public List<DefaulterReportResponse> getDefaultersReport(UUID societyId, String block, UUID flatId) {
        Set<UUID> scope = flatScope(societyId, block, flatId);
        List<DefaulterReportResponse> rows = getDefaultersReport(societyId);
        return scope == null ? rows : rows.stream().filter(r -> scope.contains(r.getFlatId())).toList();
    }

    public List<CollectionReportResponse> getCollectionReport(UUID societyId, String block, UUID flatId) {
        Set<UUID> scope = flatScope(societyId, block, flatId);
        List<CollectionReportResponse> rows = getCollectionReport(societyId);
        return scope == null ? rows : rows.stream().filter(r -> scope.contains(r.getFlatId())).toList();
    }

    /** RP-003: non-deleted expenses dated from..to (inclusive), grouped by category name. */
    public ExpenseReportResponse getExpenseReport(UUID societyId, LocalDate from, LocalDate to, UUID categoryId) {
        if (from == null || to == null || from.isAfter(to)) {
            throw new BadRequestException("Give from and to dates, with from not after to");
        }
        Map<UUID, ExpenseCategory> categories = expenseCategoryRepository.findBySocietyId(societyId).stream()
                .collect(Collectors.toMap(ExpenseCategory::getId, Function.identity()));
        if (categoryId != null && !categories.containsKey(categoryId)) {
            throw new ResourceNotFoundException("Expense category not found");
        }
        List<Expense> expenses = expenseRepository.findBySocietyIdAndDeletedFalseOrderByExpenseDateDesc(societyId).stream()
                .filter(e -> !e.getExpenseDate().isBefore(from) && !e.getExpenseDate().isAfter(to))
                .filter(e -> categoryId == null || categoryId.equals(e.getCategoryId()))
                .sorted(Comparator.comparing(Expense::getExpenseDate).thenComparing(Expense::getCreatedAt,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();

        List<ExpenseReportResponse.CategoryTotal> groups = expenses.stream()
                .collect(Collectors.groupingBy(Expense::getCategoryId))
                .entrySet().stream()
                .map(entry -> {
                    ExpenseCategory category = categories.get(entry.getKey());
                    List<ExpenseReportResponse.Item> items = entry.getValue().stream()
                            .map(e -> new ExpenseReportResponse.Item(e.getId(), e.getExpenseDate(), e.getVendor(),
                                    e.getDescription(), e.getAmountPaise()))
                            .toList();
                    return new ExpenseReportResponse.CategoryTotal(entry.getKey(),
                            category == null ? "Unknown category" : category.getName(),
                            items.stream().mapToLong(ExpenseReportResponse.Item::amountPaise).sum(), items);
                })
                .sorted(Comparator.comparing(g -> g.categoryName().toLowerCase(Locale.ROOT)))
                .toList();

        return new ExpenseReportResponse(from, to, categoryId,
                groups.stream().mapToLong(ExpenseReportResponse.CategoryTotal::totalPaise).sum(),
                expenses.size(), groups);
    }

    public List<DefaulterReportResponse> getDefaultersReport(UUID societyId) {
        // A defaulter owes money on a bill whose due date has passed (IST). Bills not yet due
        // are not defaults, even if unpaid.
        LocalDate today = AppTime.today();
        List<Bill> overdueBills = billRepository.findBySocietyIdAndStatusIn(
                societyId, List.of("PENDING", "PARTIALLY_PAID", "OVERDUE")).stream()
                .filter(b -> b.getDueDate() != null && b.getDueDate().isBefore(today))
                .filter(b -> b.outstandingPaise() > 0)
                .toList();

        return overdueBills.stream()
                .collect(Collectors.groupingBy(Bill::getFlatId))
                .entrySet().stream()
                .map(entry -> {
                    UUID flatId = entry.getKey();
                    List<Bill> flatBills = entry.getValue();
                    
                    String flatCode = flatBills.isEmpty() ? "UNKNOWN" : flatBills.get(0).getAptCode();
                    long totalDue = flatBills.stream().mapToLong(b -> b.outstandingPaise()).sum();
                    
                    DefaulterReportResponse response = new DefaulterReportResponse();
                    response.setFlatId(flatId);
                    response.setFlatCode(flatCode);
                    response.setTotalDuePaise(totalDue);
                    response.setUnpaidBillsCount(flatBills.size());
                    return response;
                })
                .collect(Collectors.toList());
    }

    private static List<String> labels(List<Payment> payments, Function<Payment, PaymentActor> actor) {
        return payments.stream().map(actor).filter(java.util.Objects::nonNull).map(PaymentActor::label)
                .distinct().sorted().toList();
    }

    /** Ledger references of credit that arrived from the bank (Dr BANK / Cr RESIDENT_ADVANCE). */
    private static final Set<String> CREDIT_FROM_BANK = Set.of("PAYMENT_SUBMISSION", "ADVANCE");

    public List<CollectionReportResponse> getCollectionReport(UUID societyId) {
        // Collected = CONFIRMED money received. Credit spent on a bill (ADVANCE) was counted when it came in,
        // so it has its own column. FLAGGED (possible duplicates) are shown separately so the
        // committee can review them; PENDING/FAILED are ignored.
        List<Payment> allPayments = paymentRepository.findBySocietyIdOrderByPaymentDateDesc(societyId).stream()
                .filter(p -> "CONFIRMED".equals(p.getStatus()) || "FLAGGED".equals(p.getStatus()))
                .toList();
        // L2: money that came in straight to a flat's credit (a UTR's extra, a part its bill could not take, an
        // online excess) is received money too; the ADVANCE payment that later spends it is not counted again.
        Map<UUID, List<LedgerEntry>> keptAsCredit = ledgerEntryRepository
                .findBySocietyIdAndAccountTypeOrderByCreatedAtDesc(societyId, AdvanceService.ACCOUNT).stream()
                .filter(e -> e.getFlatId() != null && "CREDIT".equals(e.getEntryType())
                        && CREDIT_FROM_BANK.contains(e.getReferenceType()))
                .collect(Collectors.groupingBy(LedgerEntry::getFlatId));
        Map<UUID, List<Payment>> byFlat = new java.util.LinkedHashMap<>(
                allPayments.stream().collect(Collectors.groupingBy(Payment::getFlatId)));
        keptAsCredit.keySet().forEach(flatId -> byFlat.putIfAbsent(flatId, List.of()));

        PaymentAuditTrail.Trail trail = auditTrail.of(allPayments);
        return byFlat
                .entrySet().stream()
                .map(entry -> {
                    UUID flatId = entry.getKey();
                    List<LedgerEntry> credits = keptAsCredit.getOrDefault(flatId, List.of());
                    long credit = credits.stream().mapToLong(LedgerEntry::getAmountPaise).sum();
                    List<Payment> flaggedPayments = entry.getValue().stream()
                            .filter(p -> "FLAGGED".equals(p.getStatus())).toList();
                    List<Payment> flatPayments = entry.getValue().stream()
                            .filter(p -> "CONFIRMED".equals(p.getStatus()) && !"ADVANCE".equals(p.getPaymentMethod())).toList();
                    
                    String flatCode = entry.getValue().isEmpty() ? credits.get(0).getAptCode()
                            : entry.getValue().get(0).getAptCode();
                    long totalCollected = flatPayments.stream().mapToLong(Payment::getAmountPaise).sum() + credit;
                    
                    CollectionReportResponse response = new CollectionReportResponse();
                    response.setFlatId(flatId);
                    response.setFlatCode(flatCode);
                    response.setTotalCollectedPaise(totalCollected);
                    response.setKeptAsCreditPaise(credit);
                    response.setPaidFromCreditPaise(entry.getValue().stream()
                            .filter(p -> "CONFIRMED".equals(p.getStatus()) && "ADVANCE".equals(p.getPaymentMethod()))
                            .mapToLong(Payment::getAmountPaise).sum());
                    response.setPaymentsCount(flatPayments.size());
                    response.setEnteredBy(labels(entry.getValue(), trail::enteredBy));
                    response.setConfirmedBy(labels(entry.getValue(), trail::confirmedBy));
                    response.setFlaggedPaise(flaggedPayments.stream().mapToLong(Payment::getAmountPaise).sum());
                    
                    if (!flatPayments.isEmpty()) {
                        // Assuming list is sorted desc, but to be sure:
                        response.setLastPaymentDate(
                            flatPayments.stream().map(Payment::getPaymentDate).max(java.time.LocalDate::compareTo).orElse(null)
                        );
                    }
                    
                    return response;
                })
                .collect(Collectors.toList());
    }
}
