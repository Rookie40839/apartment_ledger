package com.apartmentledger.operations.dto;

import java.time.OffsetDateTime;
import java.util.List;

public record CreatePollRequest(String title, String description, OffsetDateTime expiresAt, List<String> options) {}
