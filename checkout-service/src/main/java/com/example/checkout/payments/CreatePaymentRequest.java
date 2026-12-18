package com.example.checkout.payments;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonInclude;

/** {@code note} is optional and left out of the JSON when null. */
public record CreatePaymentRequest(
        String orderId,
        BigDecimal amount,
        String currency,
        @JsonInclude(JsonInclude.Include.NON_NULL) String note) {

    public CreatePaymentRequest(String orderId, BigDecimal amount, String currency) {
        this(orderId, amount, currency, null);
    }
}
