package com.asthor.coreservice.dto;

import com.asthor.coreservice.domain.enums.AssetStatus;
import com.asthor.coreservice.domain.enums.AssetType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AssetDTO {

    private Long id;

    @NotBlank(message = "Name is mandatory")
    private String name;

    @NotNull(message = "Type is mandatory")
    private AssetType type;

    private String ipAddress;

    @NotNull(message = "Status is mandatory")
    private AssetStatus status;

    private LocalDateTime createdAt;
}
