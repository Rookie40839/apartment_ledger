package com.apartmentledger.accounting.repository;

import com.apartmentledger.accounting.entity.LedgerEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {
    /** Every entry of the society, newest first, read a thousand at a time. Use inside a transaction and close it. */
    @org.springframework.data.jpa.repository.QueryHints(@jakarta.persistence.QueryHint(
            name = org.hibernate.jpa.HibernateHints.HINT_FETCH_SIZE, value = "1000"))
    @org.springframework.data.jpa.repository.Query(
            "select e from LedgerEntry e where e.societyId = :societyId order by e.createdAt desc, e.id")
    java.util.stream.Stream<LedgerEntry> streamBySocietyId(
            @org.springframework.data.repository.query.Param("societyId") UUID societyId);
    List<LedgerEntry> findBySocietyIdAndAccountTypeOrderByCreatedAtDesc(UUID societyId, String accountType);
    List<LedgerEntry> findByFlatIdOrderByCreatedAtDesc(UUID flatId);
    List<LedgerEntry> findByReferenceTypeAndReferenceId(String referenceType, UUID referenceId);

    /**
     * F2: money that came from the bank straight into flats' credit since [from] (a UTR's extra, a part its bill
     * could not take, an online excess). Credit spent on bills is not new money and is not in here.
     */
    @org.springframework.data.jpa.repository.Query("""
            select coalesce(sum(e.amountPaise), 0) from LedgerEntry e where e.societyId = :societyId
              and e.accountType = 'RESIDENT_ADVANCE' and e.entryType = 'CREDIT'
              and e.referenceType in ('PAYMENT_SUBMISSION', 'ADVANCE') and e.createdAt >= :from""")
    long sumCreditFromBankSince(@org.springframework.data.repository.query.Param("societyId") UUID societyId,
                                @org.springframework.data.repository.query.Param("from") java.time.ZonedDateTime from);
    boolean existsByRazorpayPaymentIdAndAccountType(String razorpayPaymentId, String accountType);
    List<LedgerEntry> findBySocietyIdAndFlatIdAndAccountTypeOrderByCreatedAtAsc(UUID societyId, UUID flatId, String accountType);

    /** One account's debits and credits, in paise. */
    interface AccountTotals {
        String getAccount();

        long getDebitPaise();

        long getCreditPaise();
    }

    @org.springframework.data.jpa.repository.Query("""
            select e.accountType as account,
                   sum(case when e.entryType = 'DEBIT' then e.amountPaise else 0L end) as debitPaise,
                   sum(case when e.entryType = 'CREDIT' then e.amountPaise else 0L end) as creditPaise
              from LedgerEntry e where e.societyId = :societyId group by e.accountType""")
    List<AccountTotals> sumByAccount(@org.springframework.data.repository.query.Param("societyId") UUID societyId);

    /** One account's debits minus its credits, in paise. */
    interface AccountNet {
        String getAccount();

        Long getNetPaise();
    }

    /**
     * Income and expenditure entries of the period (from and to inclusive). An entry about a bill belongs to the
     * first day of the bill's month and an entry about an expense to the expense's date, whenever they were posted,
     * so a reversal cancels in the same period. Write-offs and manual journals belong to the day (IST) they were posted.
     */
    @org.springframework.data.jpa.repository.Query(nativeQuery = true, value = """
            select e.account_type as "account",
                   cast(sum(case when e.entry_type = 'DEBIT' then e.amount_paise else -e.amount_paise end) as bigint) as "netPaise"
              from ledger_entries e
              left join bills b on b.id = e.reference_id and b.society_id = e.society_id and e.account_type <> 'WRITE_OFF'
              left join expenses x on x.id = e.reference_id and x.society_id = e.society_id and e.account_type = 'EXPENSE'
             where e.society_id = :societyId
               and e.account_type in ('MAINTENANCE_INCOME', 'LATE_FEE', 'SPECIAL_CHARGE', 'EXPENSE', 'WRITE_OFF', 'MANUAL')
               and coalesce(b.billing_month, x.expense_date, cast(e.created_at at time zone 'Asia/Kolkata' as date))
                   between :from and :to
             group by e.account_type
             order by e.account_type""")
    List<AccountNet> sumIncomeAndExpenditure(@org.springframework.data.repository.query.Param("societyId") UUID societyId,
                                             @org.springframework.data.repository.query.Param("from") java.time.LocalDate from,
                                             @org.springframework.data.repository.query.Param("to") java.time.LocalDate to);
}
