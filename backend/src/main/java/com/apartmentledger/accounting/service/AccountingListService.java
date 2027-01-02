package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.AdminPaymentDto;
import com.apartmentledger.accounting.dto.BillFilter;
import com.apartmentledger.accounting.dto.BillSummaryResponse;
import com.apartmentledger.accounting.dto.BilledFlatDto;
import com.apartmentledger.accounting.dto.ExpensePageResponse;
import com.apartmentledger.accounting.dto.FlatOptionDto;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.Expense;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.ExpenseRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.common.paging.PageResponse;
import com.apartmentledger.common.paging.Paging;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The admin's long lists of bills, payments and expenses, a page at a time, filtered and summed by the database. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AccountingListService {

    private static final LocalDate FIRST_DAY = LocalDate.of(1900, 1, 1);
    private static final LocalDate LAST_DAY = LocalDate.of(3000, 1, 1);

    private final BillRepository billRepository;
    private final PaymentRepository paymentRepository;
    private final ExpenseRepository expenseRepository;
    private final PaymentAuditTrail paymentAuditTrail;
    private final FlatRepository flatRepository;
    private final ResidentRepository residentRepository;

    /** {@code search} matches part of the apartment code; {@code aptCode} matches all of it. */
    public PageResponse<Bill> bills(UUID societyId, BillFilter filter, YearMonth month, String search, String aptCode,
                                    UUID flatId, int page, int size) {
        LocalDate today = AppTime.today();
        Specification<Bill> where = (bill, query, cb) -> {
            List<Predicate> all = new ArrayList<>();
            all.add(cb.equal(bill.get("societyId"), societyId));
            if (month != null) {
                all.add(cb.greaterThanOrEqualTo(bill.get("billingMonth"), month.atDay(1)));
                all.add(cb.lessThan(bill.get("billingMonth"), month.plusMonths(1).atDay(1)));
            }
            if (Paging.given(search)) all.add(Paging.contains(cb, bill.get("aptCode"), search));
            if (Paging.given(aptCode)) all.add(cb.equal(bill.get("aptCode"), aptCode));
            if (flatId != null) all.add(cb.equal(bill.get("flatId"), flatId));
            all.add(matches(filter, bill, cb, today));
            return cb.and(all.toArray(new Predicate[0]));
        };
        return PageResponse.of(Paging.find(billRepository, where, page, size,
                Sort.by(Sort.Order.desc("billingMonth"), Sort.Order.asc("aptCode"), Sort.Order.asc("id"))));
    }

    /** The same rules as the apps' own (utrPayment.ts, dues_repository.dart) and as BillRepository.summarize. */
    private static Predicate matches(BillFilter filter, Root<Bill> bill, CriteriaBuilder cb, LocalDate today) {
        Predicate due = cb.and(
                cb.not(bill.get("status").in("PAID", "VOID", "CANCELLED")),
                cb.gt(cb.diff(cb.diff(bill.<Long>get("totalPaise"), bill.<Long>get("amountPaidPaise")), bill.<Long>get("writtenOffPaise")), 0L));
        Predicate overdue = cb.and(due,
                cb.or(cb.equal(bill.get("status"), "OVERDUE"), cb.lessThan(bill.get("dueDate"), today)));
        return switch (filter) {
            case ALL -> cb.conjunction();
            case PAID -> cb.equal(bill.get("status"), "PAID");
            case PENDING -> cb.and(cb.equal(bill.get("status"), "PENDING"), cb.not(overdue));
            case PARTIALLY_PAID -> cb.equal(bill.get("status"), "PARTIALLY_PAID");
            case OVERDUE -> overdue;
            case DUE -> due;
            case VOID -> bill.get("status").in("VOID", "CANCELLED");
        };
    }

    public BillSummaryResponse billSummary(UUID societyId, YearMonth month) {
        BillRepository.BillTotals t = billRepository.summarize(societyId,
                month == null ? FIRST_DAY : month.atDay(1),
                month == null ? LAST_DAY : month.plusMonths(1).atDay(1), AppTime.today());
        return new BillSummaryResponse(t.getBillCount(), t.getBilledPaise(), t.getCollectedPaise(), t.getDuePaise(),
                t.getOverduePaise(), billRepository.findBillingMonths(societyId));
    }

    /** Every flat of the society, so a form can say why one cannot be used instead of leaving it out. */
    public List<FlatOptionDto> flats(UUID societyId) {
        Map<UUID, String> codes = residentRepository.findBySocietyIdAndStatus(societyId, "ACTIVE").stream()
                .filter(r -> r.getFlatId() != null && r.getAptCode() != null)
                .collect(Collectors.toMap(Resident::getFlatId, Resident::getAptCode, (first, other) -> first));
        return flatRepository.findBySocietyId(societyId).stream()
                .map(f -> new FlatOptionDto(f.getId(), f.label(), f.getBlock(), codes.get(f.getId())))
                .toList();
    }

    /** Flats that have bills; for a flat billed under several codes, the newest first. */
    public List<BilledFlatDto> billedFlats(UUID societyId) {
        return billRepository.findBilledFlats(societyId);
    }

    /** V3: with who entered each payment and who confirmed or rejected it. {@code decidedOnly} leaves out the ones still waiting for the committee. */
    public PageResponse<AdminPaymentDto> payments(UUID societyId, boolean decidedOnly, int page, int size) {
        Specification<Payment> where = (payment, query, cb) -> {
            Predicate society = cb.equal(payment.get("societyId"), societyId);
            return decidedOnly ? cb.and(society, cb.not(payment.get("status").in("FLAGGED", "SUBMITTED"))) : society;
        };
        Page<Payment> found = Paging.find(paymentRepository, where, page, size,
                Sort.by(Sort.Order.desc("paymentDate"), Sort.Order.desc("createdAt"), Sort.Order.asc("id")));
        return PageResponse.of(found, payments -> {
            PaymentAuditTrail.Trail trail = paymentAuditTrail.of(payments);
            return payments.stream().map(p -> AdminPaymentDto.of(p, trail)).toList();
        });
    }

    public ExpensePageResponse expenses(UUID societyId, UUID categoryId, int page, int size) {
        Specification<Expense> where = (expense, query, cb) -> {
            Predicate live = cb.and(cb.equal(expense.get("societyId"), societyId), cb.isFalse(expense.get("deleted")));
            return categoryId == null ? live : cb.and(live, cb.equal(expense.get("categoryId"), categoryId));
        };
        Page<Expense> found = Paging.find(expenseRepository, where, page, size,
                Sort.by(Sort.Order.desc("expenseDate"), Sort.Order.desc("createdAt"), Sort.Order.asc("id")));
        long sum = categoryId == null ? expenseRepository.sumLive(societyId)
                : expenseRepository.sumLiveInCategory(societyId, categoryId);
        return new ExpensePageResponse(found.getContent(), found.getNumber(), found.getSize(), found.getTotalElements(), sum);
    }
}
