package com.example.checkout.payments;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * The part of a payments-service payment that checkout reads. Other fields in the
 * response (orderId, createdAt, anything added later) are ignored on purpose.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Payment(Long id, BigDecimal amount, String currency, PaymentStatus status) {
}
