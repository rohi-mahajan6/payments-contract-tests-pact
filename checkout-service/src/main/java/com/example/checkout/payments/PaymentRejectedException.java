package com.example.checkout.payments;

/** payments-service answered 422: the request was understood but refused. */
public class PaymentRejectedException extends RuntimeException {

    public PaymentRejectedException(String reason) {
        super(reason);
    }
}
