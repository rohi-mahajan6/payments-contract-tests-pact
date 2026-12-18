package com.example.payments.domain;

public class PaymentNotFoundException extends RuntimeException {

    public PaymentNotFoundException(long id) {
        super("payment " + id + " not found");
    }
}
