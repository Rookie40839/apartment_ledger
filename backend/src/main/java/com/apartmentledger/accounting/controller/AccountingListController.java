package com.apartmentledger.accounting.controller;

import com.apartmentledger.accounting.dto.AdminPaymentDto;
import com.apartmentledger.accounting.dto.BillFilter;
import com.apartmentledger.accounting.dto.BillSummaryResponse;
import com.apartmentledger.accounting.dto.BilledFlatDto;
import com.apartmentledger.accounting.dto.FlatOptionDto;
import com.apartmentledger.accounting.dto.ExpensePageResponse;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.service.AccountingListService;
import com.apartmentledger.common.paging.PageResponse;
import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The accounting lists a page at a time. Read only, so AUDITOR included; the society is always the caller's own. */
@RestController
@RequestMapping(value = "/api/v1/admin/accounting", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT', 'AUDITOR')")
public class AccountingListController {

    private final AccountingListService lists;

    /** {@code month} is yyyy-MM. {@code q} matches part of the apartment code, {@code aptCode} all of it. */
    @GetMapping("/bills/page")
    public PageResponse<Bill> bills(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                    @RequestParam(defaultValue = "ALL") BillFilter filter,
                                    @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
                                    @RequestParam(required = false) String q,
                                    @RequestParam(required = false) String aptCode,
                                    @RequestParam(required = false) UUID flatId,
                                    @RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "50") int size) {
        return lists.bills(principal.societyId(), filter, month, q, aptCode, flatId, page, size);
    }

    @GetMapping("/bills/summary")
    public BillSummaryResponse billSummary(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                           @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month) {
        return lists.billSummary(principal.societyId(), month);
    }

    /** Every flat, billed or not, for forms that pick one. /admin/flats is for admins only; accountants need this too. */
    @GetMapping("/flats")
    public List<FlatOptionDto> flats(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return lists.flats(principal.societyId());
    }

    /** Only the flats that have bills. Kept for website tabs opened before /flats existed. */
    @GetMapping("/bills/flats")
    public List<BilledFlatDto> billedFlats(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return lists.billedFlats(principal.societyId());
    }

    @GetMapping("/payments/page")
    public PageResponse<AdminPaymentDto> payments(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                  @RequestParam(defaultValue = "false") boolean decidedOnly,
                                                  @RequestParam(defaultValue = "0") int page,
                                                  @RequestParam(defaultValue = "50") int size) {
        return lists.payments(principal.societyId(), decidedOnly, page, size);
    }

    @GetMapping("/expenses/page")
    public ExpensePageResponse expenses(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                        @RequestParam(required = false) UUID categoryId,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "50") int size) {
        return lists.expenses(principal.societyId(), categoryId, page, size);
    }
}
