package com.aistudy.assistant.admin.dto;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConfirmAdminImportRequest {

    @NotNull(message = "Thiếu mã phiên import (importId)")
    private Long importId;

    @Builder.Default
    private boolean ignoreConflicts = false;
}
