package com.apartmentledger.accounting.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class RazorpayOrderResponse {
    private String orderId;
    private String keyId;
    private String currency;
    private long amount;
    private String name;
    private String description;
    private String prefillName;
    private String prefillEmail;
    private String prefillContact;
}
