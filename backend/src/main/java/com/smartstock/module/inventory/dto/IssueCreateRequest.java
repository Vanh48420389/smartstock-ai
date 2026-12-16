package com.smartstock.module.inventory.dto;

import com.smartstock.module.inventory.entity.IssueType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

/**
 * Request payload for creating and immediately confirming an outbound stock issue.
 */
public record IssueCreateRequest(
        IssueType issueType,

        @Size(max = 200, message = "Tên khách hàng tối đa 200 ký tự")
        String customerName,

        @Size(max = 30, message = "Số điện thoại khách hàng tối đa 30 ký tự")
        String customerPhone,

        LocalDate issueDate,

        String note,

        @NotEmpty(message = "Danh sách mặt hàng xuất không được để trống")
        List<@NotNull(message = "Chi tiết mặt hàng không được để trống") @Valid IssueItemRequest> items
) {
}
