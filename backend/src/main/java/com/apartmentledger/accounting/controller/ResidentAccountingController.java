package com.apartmentledger.accounting.controller;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.dto.RazorpayOrderRequest;
import com.apartmentledger.accounting.dto.RazorpayOrderResponse;
import com.apartmentledger.accounting.service.RazorpayService;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/resident/accounting")
@RequiredArgsConstructor
public class ResidentAccountingController {

    private final BillRepository billRepository;
    private final ResidentRepository residentRepository;
    private final RazorpayService razorpayService;
    
    @Value("${app.razorpay.key-id}")
    private String razorpayKeyId;

    @GetMapping("/bills/flat")
    public ResponseEntity<List<Bill>> getMyBills(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        Resident resident = residentRepository.findById(principal.userId())
                .orElseThrow(() -> new RuntimeException("Resident not found"));
        return ResponseEntity.ok(billRepository.findByFlatIdOrderByBillingMonthDesc(resident.getFlatId()));
    }

    @PostMapping("/payments/create-order")
    public ResponseEntity<RazorpayOrderResponse> createPaymentOrder(
            @Valid @RequestBody RazorpayOrderRequest request,
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal) {

        // Verify the bill actually belongs to this resident's flat before creating a
        // payment order for it. Previously this check was skipped entirely, meaning
        // any authenticated resident could create a valid Razorpay order for ANY
        // bill in the system just by supplying its billId.
        Resident resident = residentRepository.findById(principal.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Resident not found"));

        Bill bill = billRepository.findById(request.getBillId())
                .orElseThrow(() -> new ResourceNotFoundException("Bill not found"));

        if (!bill.getFlatId().equals(resident.getFlatId())) {
            throw new BadRequestException("Bill does not belong to your flat");
        }

        String orderId = razorpayService.createOrder(request.getAmount(), request.getBillId().toString());

        RazorpayOrderResponse response = new RazorpayOrderResponse(
                orderId,
                razorpayKeyId,
                "INR",
                request.getAmount().longValue(),
                "Apartment Ledger",
                "Maintenance Payment for Bill " + request.getBillId(),
                resident.getFullName(),
                resident.getEmail(),
                resident.getMobile()
        );
        
        return ResponseEntity.ok(response);
    }
}
