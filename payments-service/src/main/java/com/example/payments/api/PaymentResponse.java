package com.example.payments.api;

import java.math.BigDecimal;
import java.time.Instant;

import com.example.payments.domain.Payment;
import com.example.payments.domain.PaymentStatus;

public record PaymentResponse(
        Long id,
        String orderId,
        BigDecimal amount,
        String currency,
        PaymentStatus status,
        Instant createdAt,
        String note) {

    static PaymentResponse from(Payment payment) {
        return new PaymentResponse(
                payment.getId(),
                payment.getOrderId(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getStatus(),
                payment.getCreatedAt(),
                payment.getNote());
    }
}
