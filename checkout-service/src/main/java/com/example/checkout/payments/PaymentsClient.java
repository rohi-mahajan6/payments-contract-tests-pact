package com.example.checkout.payments;

import java.io.IOException;
import java.io.InputStream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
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

    public Payment createPayment(CreatePaymentRequest request) {
        try {
            return restClient.post()
                    .uri("/payments")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .onStatus(status -> status.isSameCodeAs(HttpStatus.UNPROCESSABLE_ENTITY), (req, res) -> {
                        throw new PaymentRejectedException(readDetail(res));
                    })
                    .onStatus(HttpStatusCode::isError, (req, res) -> {
                        throw unexpectedStatus(res);
                    })
                    .body(Payment.class);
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
                "payments-service returned " + response.getStatusCode().value() + ": " + readDetail(response));
    }

    /** Reads "detail" from a problem+json body; falls back to the status text if the body is not that. */
    private static String readDetail(ClientHttpResponse response) throws IOException {
        try (InputStream body = response.getBody()) {
            JsonNode node = ERROR_READER.readTree(body);
            if (node != null && node.hasNonNull("detail")) {
                return node.get("detail").asText();
            }
        } catch (IOException e) {
            // not JSON; use the status text below
        }
        return response.getStatusText();
    }
}
