package com.apartmentledger.operations.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record CreateComplaintRequest(
        @NotNull(message = "categoryId is required")
        UUID categoryId,

        @NotBlank(message = "title is required")
        @Size(max = 100, message = "title must be at most 100 characters")
        String title,

        @NotBlank(message = "description is required")
        String description,

        @Size(max = 3, message = "At most 3 attachments are allowed")
        List<String> attachmentKeys
) {}
