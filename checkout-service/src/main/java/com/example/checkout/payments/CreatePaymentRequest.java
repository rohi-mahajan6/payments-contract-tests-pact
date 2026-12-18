package com.example.checkout.payments;

import java.math.BigDecimal;

public record CreatePaymentRequest(String orderId, BigDecimal amount, String currency) {
}
