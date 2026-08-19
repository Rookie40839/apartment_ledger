package com.apartmentledger.accounting.repository;

import com.apartmentledger.accounting.entity.Bill;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BillRepository extends JpaRepository<Bill, UUID> {
    List<Bill> findBySocietyIdOrderByBillingMonthDesc(UUID societyId);
    List<Bill> findByFlatIdOrderByBillingMonthDesc(UUID flatId);
    List<Bill> findBySocietyId(UUID societyId);
    List<Bill> findByFlatId(UUID flatId);
    Optional<Bill> findByFlatIdAndBillingMonthAndBillType(UUID flatId, LocalDate billingMonth, String billType);
    List<Bill> findBySocietyIdAndStatus(UUID societyId, String status);
    List<Bill> findBySocietyIdAndStatusIn(UUID societyId, List<String> statuses);
}
