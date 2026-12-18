package com.example.payments.domain;

/** The orderId already has a payment, and this request asks for a different amount or currency. */
public class OrderConflictException extends RuntimeException {

    private final String orderId;
    private final long existingPaymentId;

    public OrderConflictException(String orderId, long existingPaymentId) {
        super("order " + orderId + " already has payment " + existingPaymentId
                + " with a different amount or currency");
        this.orderId = orderId;
        this.existingPaymentId = existingPaymentId;
    }

    public String getOrderId() {
        return orderId;
    }

    public long getExistingPaymentId() {
        return existingPaymentId;
    }
}
