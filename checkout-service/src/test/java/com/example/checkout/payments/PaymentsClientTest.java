package com.example.checkout.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.math.BigDecimal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class PaymentsClientTest {

    private static final String BASE_URL = "http://payments.test";
    private static final MediaType PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON;
    private static final String PAYMENT_5 = "{\"id\":5,\"amount\":1.00,\"currency\":\"USD\",\"status\":\"PENDING\"}";

    private MockRestServiceServer server;
    private PaymentsClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new PaymentsClient(builder, BASE_URL);
    }

    @Test
    void readsPaymentAndIgnoresFieldsCheckoutDoesNotUse() {
        server.expect(requestTo(BASE_URL + "/payments/7"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"id":7,"orderId":"ORD-7","amount":10.10,"currency":"USD","status":"SETTLED",
                         "createdAt":"2026-01-01T00:00:00Z","feeAmount":0.30}
                        """, MediaType.APPLICATION_JSON));

        Payment payment = client.getPayment(7);

        assertThat(payment).isEqualTo(new Payment(7L, new BigDecimal("10.10"), "USD", PaymentStatus.SETTLED));
    }

    @Test
    void mapsUnprocessableEntityToRejectedWithProblemDetail() {
        server.expect(requestTo(BASE_URL + "/payments"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY)
                        .contentType(PROBLEM_JSON)
                        .body("{\"status\":422,\"detail\":\"amount must be greater than 0\"}"));

        assertThatThrownBy(() -> client.createPayment(request(BigDecimal.ZERO)))
                .isInstanceOf(PaymentRejectedException.class)
                .hasMessage("amount must be greater than 0");
    }

    @Test
    void usesStatusTextWhenRejectionBodyIsNotJson() {
        server.expect(requestTo(BASE_URL + "/payments"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY)
                        .contentType(MediaType.TEXT_PLAIN)
                        .body("nope"));

        assertThatThrownBy(() -> client.createPayment(request(BigDecimal.ONE)))
                .isInstanceOf(PaymentRejectedException.class)
                .hasMessage("Unprocessable Entity");
    }

    @Test
    void mapsNotFoundOnGetToPaymentNotFound() {
        server.expect(requestTo(BASE_URL + "/payments/999")).andRespond(withResourceNotFound());

        assertThatThrownBy(() -> client.getPayment(999))
                .isInstanceOf(PaymentNotFoundException.class)
                .hasMessage("payment 999 not found");
    }

    @Test
    void mapsServerErrorToPaymentServiceExceptionWithStatus() {
        server.expect(requestTo(BASE_URL + "/payments/1")).andRespond(withServerError());

        assertThatThrownBy(() -> client.getPayment(1))
                .isInstanceOf(PaymentServiceException.class)
                .hasMessageContaining("returned 500");
    }

    @Test
    void createdIsReportedAsNewPayment() {
        server.expect(requestTo(BASE_URL + "/payments"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.CREATED)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(PAYMENT_5));

        CreatePaymentResult result = client.createPayment(request(BigDecimal.ONE));

        assertThat(result.created()).isTrue();
        assertThat(result.payment()).isEqualTo(new Payment(5L, new BigDecimal("1.00"), "USD", PaymentStatus.PENDING));
    }

    @Test
    void okOnCreateIsAReplayOfTheStoredPayment() {
        server.expect(requestTo(BASE_URL + "/payments"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(PAYMENT_5, MediaType.APPLICATION_JSON));

        CreatePaymentResult result = client.createPayment(request(BigDecimal.ONE));

        assertThat(result.created()).isFalse();
        assertThat(result.payment().id()).isEqualTo(5L);
    }

    @Test
    void mapsConflictOnCreateToPaymentConflictWithExistingPaymentId() {
        server.expect(requestTo(BASE_URL + "/payments"))
                .andRespond(withStatus(HttpStatus.CONFLICT)
                        .contentType(PROBLEM_JSON)
                        .body("""
                                {"status":409,"detail":"order ORD-1 already has payment 5 with a different amount or currency",
                                 "orderId":"ORD-1","paymentId":5}
                                """));

        assertThatThrownBy(() -> client.createPayment(request(BigDecimal.TEN)))
                .isInstanceOfSatisfying(PaymentConflictException.class, e -> {
                    assertThat(e.getOrderId()).isEqualTo("ORD-1");
                    assertThat(e.getExistingPaymentId()).isEqualTo(5L);
                    assertThat(e.getMessage())
                            .isEqualTo("order ORD-1 already has payment 5 with a different amount or currency");
                });
    }

    @Test
    void conflictWithoutProblemBodyStillMapsToPaymentConflict() {
        server.expect(requestTo(BASE_URL + "/payments"))
                .andRespond(withStatus(HttpStatus.CONFLICT).contentType(MediaType.TEXT_PLAIN).body("conflict"));

        assertThatThrownBy(() -> client.createPayment(request(BigDecimal.TEN)))
                .isInstanceOfSatisfying(PaymentConflictException.class,
                        e -> assertThat(e.getExistingPaymentId()).isNull());
    }

    @Test
    void failsWhenStatusIsOutsideTheKnownValues() {
        server.expect(requestTo(BASE_URL + "/payments/1"))
                .andRespond(withSuccess(
                        "{\"id\":1,\"amount\":1.00,\"currency\":\"USD\",\"status\":\"COMPLETED\"}",
                        MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getPayment(1))
                .isInstanceOf(PaymentServiceException.class)
                .hasMessageContaining("COMPLETED");
    }

    @Test
    void wrapsConnectionFailureInPaymentServiceException() {
        server.expect(requestTo(BASE_URL + "/payments/1"))
                .andRespond(withException(new IOException("connection refused")));

        assertThatThrownBy(() -> client.getPayment(1))
                .isInstanceOf(PaymentServiceException.class)
                .hasRootCauseMessage("connection refused");
    }

    private static CreatePaymentRequest request(BigDecimal amount) {
        return new CreatePaymentRequest("ORD-1", amount, "USD");
    }
}
