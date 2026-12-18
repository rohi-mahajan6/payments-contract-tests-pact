package com.example.payments.api;

import java.math.BigDecimal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreatePaymentRequest(
        @NotBlank @Size(max = 64) String orderId,
        @NotNull BigDecimal amount,
        @NotBlank String currency,
        @Size(max = 255) String note) {
}
