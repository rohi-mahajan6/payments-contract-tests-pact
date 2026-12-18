package com.example.payments.contract;

import java.sql.Timestamp;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import au.com.dius.pact.provider.junit5.HttpTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.loader.PactBroker;
import au.com.dius.pact.provider.junitsupport.loader.PactBrokerConsumerVersionSelectors;
import au.com.dius.pact.provider.junitsupport.loader.SelectorBuilder;
import au.com.dius.pact.provider.spring.spring6.PactVerificationSpring6Provider;

/**
 * Verifies payments-service against every consumer pact in the broker. The real app runs
 * on a random port with a throwaway Postgres; provider states write rows straight to it.
 *
 * Broker URL, provider version, branch and result publishing come from system properties
 * (pactbroker.url, pact.provider.version, pact.provider.branch, pact.verifier.publishResults).
 */
@Tag("pact")
@Provider("payments-service")
@PactBroker(url = "${pactbroker.url:http://localhost:9292}")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class PaymentsProviderPactTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17.12-alpine");

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    /** Pacts from the consumer's main branch, plus the consumer branch with the same name as ours. */
    @PactBrokerConsumerVersionSelectors
    public static SelectorBuilder consumerVersionSelectors() {
        return new SelectorBuilder().mainBranch().matchingBranch();
    }

    @BeforeEach
    void pointVerifierAtApp(PactVerificationContext context) {
        context.setTarget(new HttpTestTarget("localhost", port));
    }

    @TestTemplate
    @ExtendWith(PactVerificationSpring6Provider.class)
    void verifyInteraction(PactVerificationContext context) {
        context.verifyInteraction();
    }

    @State("payment 123 exists")
    void payment123Exists() {
        jdbc.update("DELETE FROM payments WHERE id = 123 OR order_id = 'ORD-123'");
        jdbc.update("""
                INSERT INTO payments (id, order_id, amount, currency, status, created_at)
                VALUES (123, 'ORD-123', 25.50, 'EUR', 'SETTLED', ?)
                """, Timestamp.from(Instant.parse("2026-01-15T10:00:00Z")));
    }

    /** Used by both the identical-retry (200) and the different-amount (409) interactions. */
    @State("payment 2001 exists for order ORD-2001 with amount 10.10 USD")
    void payment2001ExistsForOrder2001() {
        jdbc.update("DELETE FROM payments WHERE id = 2001 OR order_id = 'ORD-2001'");
        jdbc.update("""
                INSERT INTO payments (id, order_id, amount, currency, status, created_at)
                VALUES (2001, 'ORD-2001', 10.10, 'USD', 'PENDING', ?)
                """, Timestamp.from(Instant.parse("2026-01-15T10:00:00Z")));
    }

    @State("no payment 999")
    void noPayment999() {
        jdbc.update("DELETE FROM payments WHERE id = 999");
    }

    @State("no payment exists for order ORD-1001")
    void noPaymentForOrder1001() {
        jdbc.update("DELETE FROM payments WHERE order_id = 'ORD-1001'");
    }
}
