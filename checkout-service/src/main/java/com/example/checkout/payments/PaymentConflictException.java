package com.example.checkout.payments;

/**
 * payments-service answered 409: the order already has a payment with a different amount
 * or currency. {@code existingPaymentId} is that payment, or null if the body did not say.
 */
public class PaymentConflictException extends RuntimeException {

    private final String orderId;
    private final Long existingPaymentId;

    public PaymentConflictException(String orderId, Long existingPaymentId, String reason) {
        super(reason);
        this.orderId = orderId;
        this.existingPaymentId = existingPaymentId;
    }

    public String getOrderId() {
        return orderId;
    }

    public Long getExistingPaymentId() {
        return existingPaymentId;
    }
}
