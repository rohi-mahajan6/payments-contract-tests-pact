package com.example.payments.domain;

public class DuplicateOrderException extends RuntimeException {

    public DuplicateOrderException(String orderId) {
        super("a payment already exists for order " + orderId);
    }
}
