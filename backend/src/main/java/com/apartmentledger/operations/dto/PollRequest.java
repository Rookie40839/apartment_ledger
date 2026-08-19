package com.apartmentledger.operations.dto;

import lombok.Data;
import java.time.OffsetDateTime;
import java.util.List;

@Data
public class PollRequest {
    private String title;
    private String description;
    private boolean isAnonymous;
    private OffsetDateTime expiresAt;
    private List<String> options;
}
