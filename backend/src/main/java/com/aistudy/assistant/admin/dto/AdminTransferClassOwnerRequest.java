package com.aistudy.assistant.admin.dto;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request payload for assigning or transferring classroom {@code OWNER_TEACHER} by an Admin.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminTransferClassOwnerRequest {

    @NotNull(message = "Vui lòng chọn giảng viên chủ nhiệm mới.")
    private Long ownerId;

    private Integer version;
}
