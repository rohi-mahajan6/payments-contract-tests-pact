package com.example.checkout.payments;

import static au.com.dius.pact.consumer.dsl.LambdaDsl.newJsonBody;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.web.client.RestClient;

import au.com.dius.pact.consumer.MockServer;
import au.com.dius.pact.consumer.dsl.PactDslWithProvider;
import au.com.dius.pact.consumer.junit5.PactConsumerTestExt;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.V4Pact;
import au.com.dius.pact.core.model.annotations.Pact;

/**
 * The contract checkout-service needs from payments-service. Response bodies list only
 * the fields checkout reads (id, amount, currency, status), so the provider is free to
 * add fields or change ones like createdAt.
 */
@Tag("pact")
@ExtendWith(PactConsumerTestExt.class)
@PactTestFor(providerName = "payments-service", pactVersion = PactSpecVersion.V4)
class PaymentsClientPactTest {

    private static final String CONSUMER = "checkout-service";
    private static final String STATUS_VALUES = "PENDING|SETTLED|FAILED";
    private static final String CURRENCY_CODE = "[A-Z]{3}";
    private static final String PAYMENT_2001_EXISTS = "payment 2001 exists for order ORD-2001 with amount 10.10 USD";
    private static final Map<String, String> JSON_REQUEST = Map.of("Content-Type", "application/json");

    @Pact(consumer = CONSUMER)
    V4Pact createPayment(PactDslWithProvider builder) {
        return builder
                .given("no payment exists for order ORD-1001")
                .uponReceiving("a request to create a payment")
                    .method("POST")
                    .path("/payments")
                    .headers(JSON_REQUEST)
                    .body(newJsonBody(body -> {
                        body.stringValue("orderId", "ORD-1001");
                        body.numberValue("amount", new BigDecimal("10.10"));
                        body.stringValue("currency", "USD");
                    }).build())
                .willRespondWith()
                    .status(201)
                    .matchHeader("Content-Type", "application/json.*", "application/json")
                    .body(newJsonBody(body -> {
                        body.integerType("id", 1001);
                        body.decimalType("amount", new BigDecimal("10.10"));
                        body.stringMatcher("currency", CURRENCY_CODE, "USD");
                        body.stringMatcher("status", STATUS_VALUES, "PENDING");
                    }).build())
                .toPact(V4Pact.class);
    }

    @Pact(consumer = CONSUMER)
    V4Pact repeatIdenticalCreate(PactDslWithProvider builder) {
        return builder
                .given(PAYMENT_2001_EXISTS)
                .uponReceiving("a repeated request to create the same payment for order ORD-2001")
                    .method("POST")
                    .path("/payments")
                    .headers(JSON_REQUEST)
                    .body(newJsonBody(body -> {
                        body.stringValue("orderId", "ORD-2001");
                        body.numberValue("amount", new BigDecimal("10.10"));
                        body.stringValue("currency", "USD");
                    }).build())
                .willRespondWith()
                    .status(200)
                    .matchHeader("Content-Type", "application/json.*", "application/json")
                    .body(newJsonBody(body -> {
                        body.integerType("id", 2001);
                        body.decimalType("amount", new BigDecimal("10.10"));
                        body.stringMatcher("currency", CURRENCY_CODE, "USD");
                        body.stringMatcher("status", STATUS_VALUES, "PENDING");
                    }).build())
                .toPact(V4Pact.class);
    }

    @Pact(consumer = CONSUMER)
    V4Pact createWithDifferentAmountForPaidOrder(PactDslWithProvider builder) {
        return builder
                .given(PAYMENT_2001_EXISTS)
                .uponReceiving("a request to create a payment for order ORD-2001 with a different amount")
                    .method("POST")
                    .path("/payments")
                    .headers(JSON_REQUEST)
                    .body(newJsonBody(body -> {
                        body.stringValue("orderId", "ORD-2001");
                        body.numberValue("amount", new BigDecimal("99.00"));
                        body.stringValue("currency", "USD");
                    }).build())
                .willRespondWith()
                    .status(409)
                    .matchHeader("Content-Type", "application/problem\\+json.*", "application/problem+json")
                    .body(newJsonBody(body -> {
                        body.integerType("paymentId", 2001);
                        body.stringType("detail",
                                "order ORD-2001 already has payment 2001 with a different amount or currency");
                    }).build())
                .toPact(V4Pact.class);
    }

    @Pact(consumer = CONSUMER)
    V4Pact getPayment(PactDslWithProvider builder) {
        return builder
                .given("payment 123 exists")
                .uponReceiving("a request for payment 123")
                    .method("GET")
                    .path("/payments/123")
                .willRespondWith()
                    .status(200)
                    .matchHeader("Content-Type", "application/json.*", "application/json")
                    .body(newJsonBody(body -> {
                        body.integerType("id", 123);
                        body.decimalType("amount", new BigDecimal("25.50"));
                        body.stringMatcher("currency", CURRENCY_CODE, "EUR");
                        body.stringMatcher("status", STATUS_VALUES, "SETTLED");
                    }).build())
                .toPact(V4Pact.class);
    }

    @Pact(consumer = CONSUMER)
    V4Pact createPaymentWithZeroAmount(PactDslWithProvider builder) {
        return builder
                .uponReceiving("a request to create a payment with amount 0")
                    .method("POST")
                    .path("/payments")
                    .headers(JSON_REQUEST)
                    .body(newJsonBody(body -> {
                        body.stringValue("orderId", "ORD-1002");
                        body.numberValue("amount", BigDecimal.ZERO);
                        body.stringValue("currency", "USD");
                    }).build())
                .willRespondWith()
                    .status(422)
                    .matchHeader("Content-Type", "application/problem\\+json.*", "application/problem+json")
                    .body(newJsonBody(body -> body.stringType("detail", "amount must be greater than 0")).build())
                .toPact(V4Pact.class);
    }

    @Pact(consumer = CONSUMER)
    V4Pact getUnknownPayment(PactDslWithProvider builder) {
        return builder
                .given("no payment 999")
                .uponReceiving("a request for payment 999 that does not exist")
                    .method("GET")
                    .path("/payments/999")
                .willRespondWith()
                    .status(404)
                .toPact(V4Pact.class);
    }

    @Test
    @PactTestFor(pactMethod = "createPayment")
    void createsPaymentAndReadsBackAmountCurrencyAndStatus(MockServer mockServer) {
        CreatePaymentResult result = clientFor(mockServer)
                .createPayment(new CreatePaymentRequest("ORD-1001", new BigDecimal("10.10"), "USD"));
        Payment payment = result.payment();

        assertThat(result.created()).isTrue();
        assertThat(payment.id()).isEqualTo(1001L);
        assertThat(payment.amount()).isEqualByComparingTo("10.10");
        assertThat(payment.currency()).isEqualTo("USD");
        assertThat(payment.status()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    @PactTestFor(pactMethod = "repeatIdenticalCreate")
    void repeatedIdenticalCreateReturnsTheStoredPayment(MockServer mockServer) {
        CreatePaymentResult result = clientFor(mockServer)
                .createPayment(new CreatePaymentRequest("ORD-2001", new BigDecimal("10.10"), "USD"));

        assertThat(result.created()).isFalse();
        assertThat(result.payment()).isEqualTo(new Payment(2001L, new BigDecimal("10.10"), "USD", PaymentStatus.PENDING));
    }

    @Test
    @PactTestFor(pactMethod = "createWithDifferentAmountForPaidOrder")
    void differentAmountForPaidOrderIsAConflictNamingTheExistingPayment(MockServer mockServer) {
        PaymentsClient client = clientFor(mockServer);

        assertThatThrownBy(() -> client.createPayment(
                        new CreatePaymentRequest("ORD-2001", new BigDecimal("99.00"), "USD")))
                .isInstanceOfSatisfying(PaymentConflictException.class, e -> {
                    assertThat(e.getOrderId()).isEqualTo("ORD-2001");
                    assertThat(e.getExistingPaymentId()).isEqualTo(2001L);
                });
    }

    @Test
    @PactTestFor(pactMethod = "getPayment")
    void fetchesExistingPaymentById(MockServer mockServer) {
        Payment payment = clientFor(mockServer).getPayment(123);

        assertThat(payment).isEqualTo(new Payment(123L, new BigDecimal("25.50"), "EUR", PaymentStatus.SETTLED));
    }

    @Test
    @PactTestFor(pactMethod = "createPaymentWithZeroAmount")
    void zeroAmountIsRejectedWithReason(MockServer mockServer) {
        PaymentsClient client = clientFor(mockServer);

        assertThatThrownBy(() -> client.createPayment(new CreatePaymentRequest("ORD-1002", BigDecimal.ZERO, "USD")))
                .isInstanceOf(PaymentRejectedException.class)
                .hasMessage("amount must be greater than 0");
    }

    @Test
    @PactTestFor(pactMethod = "getUnknownPayment")
    void unknownPaymentIdIsReportedAsNotFound(MockServer mockServer) {
        PaymentsClient client = clientFor(mockServer);

        assertThatThrownBy(() -> client.getPayment(999)).isInstanceOf(PaymentNotFoundException.class);
    }

    private static PaymentsClient clientFor(MockServer mockServer) {
        return new PaymentsClient(RestClient.builder(), mockServer.getUrl());
    }
}
