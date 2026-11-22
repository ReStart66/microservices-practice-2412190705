package com.zjgsu.lby.workorder.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record ReleaseReservationRequest(
    @NotBlank String partId,
    @NotNull @Min(1) Integer quantity
) {
}
