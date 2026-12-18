package com.example.checkout.payments;

/** Any other failure talking to payments-service: 5xx, unexpected 4xx, I/O, unreadable body. */
public class PaymentServiceException extends RuntimeException {

    public PaymentServiceException(String message) {
        super(message);
    }

    public PaymentServiceException(String message, Throwable cause) {
        super(message, cause);
    }
}
