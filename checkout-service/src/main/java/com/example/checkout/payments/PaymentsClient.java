package com.example.checkout.payments;

import java.io.IOException;
import java.io.InputStream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Component
public class PaymentsClient {

    private static final ObjectMapper ERROR_READER = new ObjectMapper();

    private final RestClient restClient;

    public PaymentsClient(RestClient.Builder builder, @Value("${payments.base-url}") String baseUrl) {
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    /** 201 and 200 are both success: 200 means payments-service replayed an identical earlier create. */
    public CreatePaymentResult createPayment(CreatePaymentRequest request) {
        try {
            ResponseEntity<Payment> response = restClient.post()
                    .uri("/payments")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .onStatus(status -> status.isSameCodeAs(HttpStatus.UNPROCESSABLE_ENTITY), (req, res) -> {
                        throw new PaymentRejectedException(readProblem(res).detail());
                    })
                    .onStatus(status -> status.isSameCodeAs(HttpStatus.CONFLICT), (req, res) -> {
                        Problem problem = readProblem(res);
                        throw new PaymentConflictException(request.orderId(), problem.paymentId(), problem.detail());
                    })
                    .onStatus(HttpStatusCode::isError, (req, res) -> {
                        throw unexpectedStatus(res);
                    })
                    .toEntity(Payment.class);
            if (response.getStatusCode().isSameCodeAs(HttpStatus.CREATED)) {
                return new CreatePaymentResult(response.getBody(), true);
            }
            if (response.getStatusCode().isSameCodeAs(HttpStatus.OK)) {
                return new CreatePaymentResult(response.getBody(), false);
            }
            throw new PaymentServiceException(
                    "payments-service returned " + response.getStatusCode().value() + " to a create");
        } catch (RestClientException e) {
            throw new PaymentServiceException("create payment failed: " + rootMessage(e), e);
        }
    }

    public Payment getPayment(long paymentId) {
        try {
            return restClient.get()
                    .uri("/payments/{id}", paymentId)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .onStatus(status -> status.isSameCodeAs(HttpStatus.NOT_FOUND), (req, res) -> {
                        throw new PaymentNotFoundException(paymentId);
                    })
                    .onStatus(HttpStatusCode::isError, (req, res) -> {
                        throw unexpectedStatus(res);
                    })
                    .body(Payment.class);
        } catch (RestClientException e) {
            throw new PaymentServiceException("get payment " + paymentId + " failed: " + rootMessage(e), e);
        }
    }

    private static String rootMessage(Exception e) {
        return NestedExceptionUtils.getMostSpecificCause(e).getMessage();
    }

    private static PaymentServiceException unexpectedStatus(ClientHttpResponse response) throws IOException {
        return new PaymentServiceException(
                "payments-service returned " + response.getStatusCode().value() + ": " + readProblem(response).detail());
    }

    private record Problem(String detail, Long paymentId) {
    }

    /**
     * Reads "detail" and "paymentId" from a problem+json body. If the body is not that,
     * detail falls back to the status text and paymentId is null.
     */
    private static Problem readProblem(ClientHttpResponse response) throws IOException {
        String detail = response.getStatusText();
        Long paymentId = null;
        try (InputStream body = response.getBody()) {
            JsonNode node = ERROR_READER.readTree(body);
            if (node != null && node.hasNonNull("detail")) {
                detail = node.get("detail").asText();
            }
            if (node != null && node.path("paymentId").canConvertToLong()) {
                paymentId = node.get("paymentId").asLong();
            }
        } catch (IOException e) {
            // not JSON; keep the status text
        }
        return new Problem(detail, paymentId);
    }
}
