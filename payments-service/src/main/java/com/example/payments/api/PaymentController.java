package com.example.payments.api;

import java.net.URI;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.payments.domain.CreateResult;
import com.example.payments.domain.Payment;
import com.example.payments.domain.PaymentService;

@RestController
@RequestMapping("/payments")
public class PaymentController {

    private final PaymentService service;

    public PaymentController(PaymentService service) {
        this.service = service;
    }

    /** 201 for a new payment; 200 with the stored payment when the same create is repeated. */
    @PostMapping
    public ResponseEntity<PaymentResponse> create(@Valid @RequestBody CreatePaymentRequest request) {
        CreateResult result = service.create(request.orderId(), request.amount(), request.currency(), request.note());
        Payment payment = result.payment();
        if (!result.created()) {
            return ResponseEntity.ok(PaymentResponse.from(payment));
        }
        return ResponseEntity
                .created(URI.create("/payments/" + payment.getId()))
                .body(PaymentResponse.from(payment));
    }

    @GetMapping("/{id}")
    public PaymentResponse get(@PathVariable long id) {
        return PaymentResponse.from(service.get(id));
    }
}
