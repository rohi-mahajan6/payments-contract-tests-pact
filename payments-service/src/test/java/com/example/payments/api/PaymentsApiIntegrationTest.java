package com.example.payments.api;

import static io.restassured.RestAssured.given;
import static io.restassured.config.JsonConfig.jsonConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import io.restassured.config.RestAssuredConfig;
import io.restassured.http.ContentType;
import io.restassured.path.json.config.JsonPathConfig.NumberReturnType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

/** payments-service over real HTTP, backed by a real Postgres. */
@Tag("integration")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class PaymentsApiIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17.12-alpine");

    // read JSON numbers as BigDecimal so 10.10 is not turned into a float
    private static final RestAssuredConfig BIG_DECIMAL_JSON =
            RestAssuredConfig.config().jsonConfig(jsonConfig().numberReturnType(NumberReturnType.BIG_DECIMAL));

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void cleanTable() {
        jdbc.update("DELETE FROM payments");
    }

    @Test
    void createsPendingPaymentAndReturns201WithLocation() {
        Response response = api()
                .body(payment("ORD-1", "10.10", "USD"))
                .post("/payments");

        response.then()
                .statusCode(201)
                .contentType(ContentType.JSON)
                .body("id", notNullValue())
                .body("orderId", equalTo("ORD-1"))
                .body("amount", equalTo(new BigDecimal("10.10")))
                .body("currency", equalTo("USD"))
                .body("status", equalTo("PENDING"))
                .body("createdAt", notNullValue());
        long id = response.jsonPath().getLong("id");
        assertThat(response.header("Location")).isEqualTo("/payments/" + id);
    }

    @Test
    void fetchesCreatedPaymentById() {
        long id = create("ORD-2", "99.99", "EUR");

        api().get("/payments/{id}", id).then()
                .statusCode(200)
                .body("id", equalTo((int) id))
                .body("orderId", equalTo("ORD-2"))
                .body("amount", equalTo(new BigDecimal("99.99")))
                .body("currency", equalTo("EUR"))
                .body("status", equalTo("PENDING"));
    }

    @Test
    void returns404ForUnknownId() {
        api().get("/payments/{id}", 424242).then()
                .statusCode(404)
                .contentType("application/problem+json")
                .body("detail", equalTo("payment 424242 not found"));
    }

    @ParameterizedTest(name = "amount {0}, currency {1} -> {2}")
    @CsvSource(delimiter = '|', textBlock = """
            0       | USD | amount must be greater than 0
            -5.00   | USD | amount must be greater than 0
            10.123  | USD | amount must have at most 2 decimal places
            10.00   | XYZ | currency XYZ is not supported
            10.00   | usd | currency usd is not supported
            """)
    void rejectsInvalidAmountOrCurrencyWith422(String amount, String currency, String detail) {
        api().body(payment("ORD-BAD", amount, currency)).post("/payments").then()
                .statusCode(422)
                .contentType("application/problem+json")
                .body("detail", equalTo(detail));

        assertThat(rowCount()).isZero();
    }

    @Test
    void rejectsMissingFieldsWith422() {
        api().body("{}").post("/payments").then()
                .statusCode(422)
                .body("detail", containsString("amount must not be null"))
                .body("detail", containsString("currency must not be blank"))
                .body("detail", containsString("orderId must not be blank"));
    }

    @Test
    void keepsTwoDecimalPlacesThroughStorageAndBack() {
        long id = create("ORD-PREC", "10.10", "USD");

        Response fetched = api().get("/payments/{id}", id);

        // the raw JSON, not just a parsed number: a client reading text must see 10.10
        assertThat(fetched.asString()).contains("\"amount\":10.10");
        assertThat(fetched.jsonPath().getObject("amount", BigDecimal.class)).isEqualTo(new BigDecimal("10.10"));
        assertThat(jdbc.queryForObject("SELECT amount FROM payments WHERE id = ?", BigDecimal.class, id))
                .isEqualTo(new BigDecimal("10.10"));
    }

    @Test
    void padsOneDecimalPlaceToTwo() {
        long id = create("ORD-PAD", "10.1", "USD");

        assertThat(api().get("/payments/{id}", id).asString()).contains("\"amount\":10.10");
    }

    @Test
    void keepsLargestAmountTheColumnAllowsWithoutRounding() {
        long id = create("ORD-BIG", "99999999999999999.99", "USD");

        assertThat(api().get("/payments/{id}", id).asString()).contains("\"amount\":99999999999999999.99");
    }

    @Test
    void rejectsSecondPaymentForSameOrderWith409() {
        create("ORD-DUP", "10.00", "USD");

        api().body(payment("ORD-DUP", "10.00", "USD")).post("/payments").then()
                .statusCode(409)
                .body("detail", equalTo("a payment already exists for order ORD-DUP"));

        assertThat(rowCount()).isEqualTo(1);
    }

    /**
     * Expected behavior: exactly one create wins (201), every other concurrent create for
     * the same orderId gets 409, and exactly one row is stored. No 500s, no duplicates.
     */
    @Test
    void concurrentCreatesForSameOrderStoreExactlyOnePayment() throws Exception {
        int requests = 10;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(requests);
        try {
            List<Future<Integer>> statuses = new ArrayList<>();
            for (int i = 0; i < requests; i++) {
                statuses.add(pool.submit(() -> {
                    start.await();
                    return api().body(payment("ORD-RACE", "50.00", "GBP")).post("/payments").statusCode();
                }));
            }
            start.countDown();

            List<Integer> codes = new ArrayList<>();
            for (Future<Integer> status : statuses) {
                codes.add(status.get(30, TimeUnit.SECONDS));
            }

            assertThat(codes).filteredOn(code -> code == 201).hasSize(1);
            assertThat(codes).filteredOn(code -> code == 409).hasSize(requests - 1);
            assertThat(jdbc.queryForObject(
                    "SELECT count(*) FROM payments WHERE order_id = 'ORD-RACE'", Integer.class)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    private RequestSpecification api() {
        return given()
                .config(BIG_DECIMAL_JSON)
                .port(port)
                .contentType(ContentType.JSON);
    }

    private long create(String orderId, String amount, String currency) {
        return api().body(payment(orderId, amount, currency)).post("/payments")
                .then().statusCode(201)
                .extract().jsonPath().getLong("id");
    }

    /** Builds the body by hand so the amount goes over the wire exactly as written. */
    private static String payment(String orderId, String amount, String currency) {
        return """
                {"orderId":"%s","amount":%s,"currency":"%s"}""".formatted(orderId, amount, currency);
    }

    private int rowCount() {
        return jdbc.queryForObject("SELECT count(*) FROM payments", Integer.class);
    }
}
