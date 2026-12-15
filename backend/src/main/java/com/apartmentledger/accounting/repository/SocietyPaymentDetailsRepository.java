package com.apartmentledger.accounting.repository;

import com.apartmentledger.accounting.entity.SocietyPaymentDetails;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SocietyPaymentDetailsRepository extends JpaRepository<SocietyPaymentDetails, UUID> {
}
