package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.DefaulterReportResponse;
import com.apartmentledger.accounting.dto.CollectionReportResponse;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.common.AppTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReportService {

    private final BillRepository billRepository;
    private final PaymentRepository paymentRepository;

    public List<DefaulterReportResponse> getDefaultersReport(UUID societyId) {
        // A defaulter owes money on a bill whose due date has passed (IST). Bills not yet due
        // are not defaults, even if unpaid.
        LocalDate today = AppTime.today();
        List<Bill> overdueBills = billRepository.findBySocietyIdAndStatusIn(
                societyId, List.of("PENDING", "PARTIALLY_PAID", "OVERDUE")).stream()
                .filter(b -> b.getDueDate() != null && b.getDueDate().isBefore(today))
                .filter(b -> b.getTotalPaise() - b.getAmountPaidPaise() > 0)
                .toList();

        return overdueBills.stream()
                .collect(Collectors.groupingBy(Bill::getFlatId))
                .entrySet().stream()
                .map(entry -> {
                    UUID flatId = entry.getKey();
                    List<Bill> flatBills = entry.getValue();
                    
                    String flatCode = flatBills.isEmpty() ? "UNKNOWN" : flatBills.get(0).getAptCode();
                    long totalDue = flatBills.stream().mapToLong(b -> b.getTotalPaise() - b.getAmountPaidPaise()).sum();
                    
                    DefaulterReportResponse response = new DefaulterReportResponse();
                    response.setFlatId(flatId);
                    response.setFlatCode(flatCode);
                    response.setTotalDuePaise(totalDue);
                    response.setUnpaidBillsCount(flatBills.size());
                    return response;
                })
                .collect(Collectors.toList());
    }

    public List<CollectionReportResponse> getCollectionReport(UUID societyId) {
        // Collected = CONFIRMED only. FLAGGED (possible duplicates) are shown separately so the
        // committee can review them; PENDING/FAILED are ignored.
        List<Payment> allPayments = paymentRepository.findBySocietyIdOrderByPaymentDateDesc(societyId).stream()
                .filter(p -> "CONFIRMED".equals(p.getStatus()) || "FLAGGED".equals(p.getStatus()))
                .toList();

        return allPayments.stream()
                .collect(Collectors.groupingBy(Payment::getFlatId))
                .entrySet().stream()
                .map(entry -> {
                    UUID flatId = entry.getKey();
                    List<Payment> flaggedPayments = entry.getValue().stream()
                            .filter(p -> "FLAGGED".equals(p.getStatus())).toList();
                    List<Payment> flatPayments = entry.getValue().stream()
                            .filter(p -> "CONFIRMED".equals(p.getStatus())).toList();
                    
                    String flatCode = entry.getValue().get(0).getAptCode();
                    long totalCollected = flatPayments.stream().mapToLong(Payment::getAmountPaise).sum();
                    
                    CollectionReportResponse response = new CollectionReportResponse();
                    response.setFlatId(flatId);
                    response.setFlatCode(flatCode);
                    response.setTotalCollectedPaise(totalCollected);
                    response.setPaymentsCount(flatPayments.size());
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
