package com.example.checkout.payments;

public class PaymentNotFoundException extends RuntimeException {

    public PaymentNotFoundException(long paymentId) {
        super("payment " + paymentId + " not found");
    }
}
