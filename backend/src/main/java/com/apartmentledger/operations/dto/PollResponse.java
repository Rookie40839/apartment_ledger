package com.apartmentledger.operations.dto;

import lombok.Data;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Data
public class PollResponse {
    private UUID id;
    private String title;
    private String description;
    private boolean isAnonymous;
    private String status;
    private OffsetDateTime expiresAt;
    private OffsetDateTime createdAt;
    private List<PollOptionDto> options;
    private boolean hasVoted; // context specific for the user requesting
    private UUID selectedOptionId; // if not anonymous, or for self
}
