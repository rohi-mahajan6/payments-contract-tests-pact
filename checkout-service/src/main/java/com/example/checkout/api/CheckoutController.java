package com.example.checkout.api;

import java.math.BigDecimal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.checkout.payments.CreatePaymentRequest;
import com.example.checkout.payments.CreatePaymentResult;
import com.example.checkout.payments.Payment;
import com.example.checkout.payments.PaymentConflictException;
import com.example.checkout.payments.PaymentNotFoundException;
import com.example.checkout.payments.PaymentRejectedException;
import com.example.checkout.payments.PaymentServiceException;
import com.example.checkout.payments.PaymentStatus;
import com.example.checkout.payments.PaymentsClient;

@RestController
@RequestMapping("/checkout")
public class CheckoutController {

    public record CheckoutRequest(
            @NotBlank String orderId, @NotNull BigDecimal amount, @NotBlank String currency, String note) {
    }

    public record CheckoutResult(
            String orderId, Long paymentId, BigDecimal amount, String currency, PaymentStatus paymentStatus,
            String note) {
    }

    private final PaymentsClient paymentsClient;

    public CheckoutController(PaymentsClient paymentsClient) {
        this.paymentsClient = paymentsClient;
    }

    /** 201 for a new payment; 200 when this exact checkout was already made (a safe retry). */
    @PostMapping
    public ResponseEntity<CheckoutResult> checkout(@Valid @RequestBody CheckoutRequest request) {
        CreatePaymentResult result = paymentsClient.createPayment(
                new CreatePaymentRequest(request.orderId(), request.amount(), request.currency(), request.note()));
        return ResponseEntity
                .status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(toResult(request.orderId(), result.payment()));
    }

    @GetMapping("/payments/{paymentId}")
    public CheckoutResult paymentStatus(@PathVariable long paymentId) {
        return toResult(null, paymentsClient.getPayment(paymentId));
    }

    private static CheckoutResult toResult(String orderId, Payment payment) {
        return new CheckoutResult(orderId, payment.id(), payment.amount(), payment.currency(), payment.status(),
                payment.note());
    }

    @ExceptionHandler(PaymentRejectedException.class)
    ProblemDetail rejected(PaymentRejectedException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, e.getMessage());
    }

    @ExceptionHandler(PaymentNotFoundException.class)
    ProblemDetail notFound(PaymentNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    /** The caller's own mistake, not an upstream failure: 409 with the payment that holds the order. */
    @ExceptionHandler(PaymentConflictException.class)
    ProblemDetail conflict(PaymentConflictException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "order " + e.getOrderId() + " was already paid with a different amount or currency");
        problem.setTitle("Order already paid");
        problem.setProperty("orderId", e.getOrderId());
        if (e.getExistingPaymentId() != null) {
            problem.setProperty("paymentId", e.getExistingPaymentId());
        }
        return problem;
    }

    @ExceptionHandler(PaymentServiceException.class)
    ProblemDetail upstreamFailed(PaymentServiceException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, e.getMessage());
    }
}
