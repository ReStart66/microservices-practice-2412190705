package com.zjgsu.lby.part.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record ReservationRequest(
    @NotBlank String workOrderId,
    @NotNull @Min(1) Integer quantity
) {
}
