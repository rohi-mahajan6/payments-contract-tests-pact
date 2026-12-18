package com.example.payments.domain;

/** The payment for an order, and whether this call stored it (false: an identical earlier create did). */
public record CreateResult(Payment payment, boolean created) {
}
