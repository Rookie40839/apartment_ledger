package com.apartmentledger.operations.dto;

import lombok.Data;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Data
public class ElectionResponse {
    private UUID id;
    private String title;
    private String description;
    private OffsetDateTime nominationStartDate;
    private OffsetDateTime nominationEndDate;
    private OffsetDateTime votingStartDate;
    private OffsetDateTime votingEndDate;
    private String status;
    private List<PositionResponse> positions;

    @Data
    public static class PositionResponse {
        private UUID id;
        private String title;
        private String description;
        private int maxWinners;
        private List<NominationResponse> nominations;
        private boolean hasVoted; // context for user
    }

    @Data
    public static class NominationResponse {
        private UUID id;
        private UUID candidateId;
        private String candidateName; // resolved from resident service later if needed
        private String manifesto;
        private String status;
        private int voteCount;
    }
}
