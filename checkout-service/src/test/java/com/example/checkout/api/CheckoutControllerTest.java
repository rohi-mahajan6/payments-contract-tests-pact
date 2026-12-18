package com.example.checkout.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.example.checkout.payments.CreatePaymentResult;
import com.example.checkout.payments.Payment;
import com.example.checkout.payments.PaymentConflictException;
import com.example.checkout.payments.PaymentServiceException;
import com.example.checkout.payments.PaymentStatus;
import com.example.checkout.payments.PaymentsClient;

/** What a checkout caller sees for each create outcome from payments-service. */
@WebMvcTest(CheckoutController.class)
class CheckoutControllerTest {

    private static final String CHECKOUT = """
            {"orderId":"ORD-1","amount":10.00,"currency":"USD"}""";
    private static final Payment PAYMENT_5 = new Payment(5L, new BigDecimal("10.00"), "USD", PaymentStatus.PENDING);

    @Autowired
    MockMvc mvc;

    @MockitoBean
    PaymentsClient paymentsClient;

    @Test
    void newPaymentIs201() throws Exception {
        given(paymentsClient.createPayment(any())).willReturn(new CreatePaymentResult(PAYMENT_5, true));

        mvc.perform(post("/checkout").contentType(MediaType.APPLICATION_JSON).content(CHECKOUT))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentId").value(5));
    }

    @Test
    void replayedPaymentIs200WithTheSamePayment() throws Exception {
        given(paymentsClient.createPayment(any())).willReturn(new CreatePaymentResult(PAYMENT_5, false));

        mvc.perform(post("/checkout").contentType(MediaType.APPLICATION_JSON).content(CHECKOUT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentId").value(5))
                .andExpect(jsonPath("$.orderId").value("ORD-1"));
    }

    @Test
    void conflictIs409NamingTheExistingPaymentNot502() throws Exception {
        given(paymentsClient.createPayment(any())).willThrow(new PaymentConflictException(
                "ORD-1", 5L, "order ORD-1 already has payment 5 with a different amount or currency"));

        mvc.perform(post("/checkout").contentType(MediaType.APPLICATION_JSON).content(CHECKOUT))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Order already paid"))
                .andExpect(jsonPath("$.detail").value(
                        "order ORD-1 was already paid with a different amount or currency"))
                .andExpect(jsonPath("$.orderId").value("ORD-1"))
                .andExpect(jsonPath("$.paymentId").value(5));
    }

    @Test
    void upstreamFailureIsStill502() throws Exception {
        given(paymentsClient.createPayment(any())).willThrow(new PaymentServiceException("payments-service returned 500"));

        mvc.perform(post("/checkout").contentType(MediaType.APPLICATION_JSON).content(CHECKOUT))
                .andExpect(status().isBadGateway());
    }
}
