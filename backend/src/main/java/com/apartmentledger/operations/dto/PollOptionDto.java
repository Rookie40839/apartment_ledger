package com.apartmentledger.operations.dto;

import lombok.Data;
import java.util.UUID;

@Data
public class PollOptionDto {
    private UUID id;
    private String text;
    private int voteCount;
}
