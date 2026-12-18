package com.example.checkout.api;

import java.math.BigDecimal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.example.checkout.payments.CreatePaymentRequest;
import com.example.checkout.payments.Payment;
import com.example.checkout.payments.PaymentNotFoundException;
import com.example.checkout.payments.PaymentRejectedException;
import com.example.checkout.payments.PaymentServiceException;
import com.example.checkout.payments.PaymentStatus;
import com.example.checkout.payments.PaymentsClient;

@RestController
@RequestMapping("/checkout")
public class CheckoutController {

    public record CheckoutRequest(@NotBlank String orderId, @NotNull BigDecimal amount, @NotBlank String currency) {
    }

    public record CheckoutResult(
            String orderId, Long paymentId, BigDecimal amount, String currency, PaymentStatus paymentStatus) {
    }

    private final PaymentsClient paymentsClient;

    public CheckoutController(PaymentsClient paymentsClient) {
        this.paymentsClient = paymentsClient;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CheckoutResult checkout(@Valid @RequestBody CheckoutRequest request) {
        Payment payment = paymentsClient.createPayment(
                new CreatePaymentRequest(request.orderId(), request.amount(), request.currency()));
        return toResult(request.orderId(), payment);
    }

    @GetMapping("/payments/{paymentId}")
    public CheckoutResult paymentStatus(@PathVariable long paymentId) {
        return toResult(null, paymentsClient.getPayment(paymentId));
    }

    private static CheckoutResult toResult(String orderId, Payment payment) {
        return new CheckoutResult(orderId, payment.id(), payment.amount(), payment.currency(), payment.status());
    }

    @ExceptionHandler(PaymentRejectedException.class)
    ProblemDetail rejected(PaymentRejectedException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, e.getMessage());
    }

    @ExceptionHandler(PaymentNotFoundException.class)
    ProblemDetail notFound(PaymentNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(PaymentServiceException.class)
    ProblemDetail upstreamFailed(PaymentServiceException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, e.getMessage());
    }
}
