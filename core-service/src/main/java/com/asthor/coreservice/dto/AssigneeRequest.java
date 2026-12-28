package com.asthor.coreservice.dto;

import com.asthor.coreservice.dto.validation.StorableText;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AssigneeRequest(
        @NotBlank(message = "Assignee is mandatory")
        @Size(max = 100, message = "Assignee must be at most 100 characters")
        @StorableText
        String assignee) {
}
