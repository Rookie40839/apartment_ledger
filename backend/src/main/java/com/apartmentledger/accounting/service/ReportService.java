package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.DefaulterReportResponse;
import com.apartmentledger.accounting.dto.CollectionReportResponse;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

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
        List<Bill> overdueBills = billRepository.findBySocietyIdAndStatusIn(
                societyId, List.of("PENDING", "PARTIALLY_PAID", "OVERDUE"));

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
        List<Payment> allPayments = paymentRepository.findBySocietyIdOrderByPaymentDateDesc(societyId);

        return allPayments.stream()
                .collect(Collectors.groupingBy(Payment::getFlatId))
                .entrySet().stream()
                .map(entry -> {
                    UUID flatId = entry.getKey();
                    List<Payment> flatPayments = entry.getValue();
                    
                    String flatCode = flatPayments.isEmpty() ? "UNKNOWN" : flatPayments.get(0).getAptCode();
                    long totalCollected = flatPayments.stream().mapToLong(Payment::getAmountPaise).sum();
                    
                    CollectionReportResponse response = new CollectionReportResponse();
                    response.setFlatId(flatId);
                    response.setFlatCode(flatCode);
                    response.setTotalCollectedPaise(totalCollected);
                    response.setPaymentsCount(flatPayments.size());
                    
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
