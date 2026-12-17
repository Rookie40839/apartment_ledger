package com.apartmentledger.accounting.controller;

import com.apartmentledger.accounting.dto.RazorpayOrderRequest;
import com.apartmentledger.accounting.dto.RazorpayOrderResponse;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.PaymentOrder;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.PaymentOrderRepository;
import com.apartmentledger.accounting.service.RazorpayService;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ForbiddenException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** Razorpay checkout orders. Exists only when Razorpay is switched on (RAZORPAY_ENABLED); otherwise 404. */
@RestController
@ConditionalOnProperty(name = "app.payments.razorpay.enabled", havingValue = "true")
@RequestMapping(value = "/api/v1/resident/accounting", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@PreAuthorize("hasRole('RESIDENT')")
public class RazorpayOrderController {

    private final BillRepository billRepository;
    private final PaymentOrderRepository paymentOrderRepository;
    private final ResidentRepository residentRepository;
    private final RazorpayService razorpayService;

    @Value("${app.razorpay.key-id}")
    private String razorpayKeyId;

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

        if (!bill.getFlatId().equals(resident.getFlatId())
                || !bill.getSocietyId().equals(principal.societyId())) {
            throw new ForbiddenException("Bill does not belong to your flat and society");
        }

        if ("VOID".equals(bill.getStatus())
                || "CANCELLED".equals(bill.getStatus())
                || "WRITTEN_OFF".equals(bill.getStatus())
                || "PAID".equals(bill.getStatus())) {
            throw new BadRequestException("Bill is not payable (status: " + bill.getStatus() + ")");
        }

        long amountPaise = bill.outstandingPaise();
        if (amountPaise <= 0) {
            throw new BadRequestException("Bill is already paid");
        }

        String orderId = paymentOrderRepository
                .findFirstByBillIdAndStatusOrderByCreatedAtDesc(bill.getId(), "CREATED")
                .filter(existing -> existing.getAmountPaise().equals(amountPaise))
                .map(PaymentOrder::getRazorpayOrderId)
                .orElseGet(() -> {
                    String newOrderId = razorpayService.createOrder(
                            java.math.BigDecimal.valueOf(amountPaise),
                            bill.getId().toString(),
                            bill.getId(),
                            bill.getSocietyId()
                    );
                    PaymentOrder order = new PaymentOrder();
                    order.setRazorpayOrderId(newOrderId);
                    order.setBillId(bill.getId());
                    order.setSocietyId(bill.getSocietyId());
                    order.setFlatId(bill.getFlatId());
                    order.setAmountPaise(amountPaise);
                    order.setStatus("CREATED");
                    paymentOrderRepository.save(order);
                    return newOrderId;
                });

        RazorpayOrderResponse response = new RazorpayOrderResponse(
                orderId,
                razorpayKeyId,
                "INR",
                amountPaise,
                "Apartment Ledger",
                "Maintenance Payment for Bill " + bill.getId(),
                resident.getFullName(),
                resident.getEmail(),
                resident.getMobile()
        );
        
        return ResponseEntity.ok(response);
    }
}
