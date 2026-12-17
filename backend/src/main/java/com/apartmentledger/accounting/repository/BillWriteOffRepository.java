package com.apartmentledger.accounting.repository;

import com.apartmentledger.accounting.entity.BillWriteOff;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BillWriteOffRepository extends JpaRepository<BillWriteOff, UUID> {
    List<BillWriteOff> findBySocietyIdOrderByCreatedAtDesc(UUID societyId);
    List<BillWriteOff> findByBillIdAndReversedAtIsNull(UUID billId);
}
