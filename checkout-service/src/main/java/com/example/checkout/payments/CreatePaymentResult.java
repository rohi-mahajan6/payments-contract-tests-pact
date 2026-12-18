package com.example.checkout.payments;

/**
 * The outcome of a create call. {@code created} is false when payments-service answered 200:
 * the same create had already been made, and {@code payment} is the one stored then.
 */
public record CreatePaymentResult(Payment payment, boolean created) {
}
