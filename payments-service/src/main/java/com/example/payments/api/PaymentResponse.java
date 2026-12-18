package com.example.payments.api;

import java.math.BigDecimal;
import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonFormat;

import com.example.payments.domain.Payment;
import com.example.payments.domain.PaymentStatus;

public record PaymentResponse(
        Long id,
        String orderId,
        BigDecimal amount,
        String currency,
        PaymentStatus status,
        // always UTC with exactly 3 fractional digits, e.g. 2026-01-15T10:00:00.000Z
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ss.SSSX", timezone = "UTC")
        Instant createdAt) {

    static PaymentResponse from(Payment payment) {
        return new PaymentResponse(
                payment.getId(),
                payment.getOrderId(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getStatus(),
                payment.getCreatedAt());
    }
}
