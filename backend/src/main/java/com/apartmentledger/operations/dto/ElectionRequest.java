package com.apartmentledger.operations.dto;

import lombok.Data;
import java.time.OffsetDateTime;
import java.util.List;

@Data
public class ElectionRequest {
    private String title;
    private String description;
    private OffsetDateTime nominationStartDate;
    private OffsetDateTime nominationEndDate;
    private OffsetDateTime votingStartDate;
    private OffsetDateTime votingEndDate;
    private List<PositionRequest> positions;

    @Data
    public static class PositionRequest {
        private String title;
        private String description;
        private int maxWinners;
    }
}
