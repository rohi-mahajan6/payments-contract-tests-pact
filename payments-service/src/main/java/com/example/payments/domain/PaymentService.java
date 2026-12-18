package com.example.payments.domain;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.payments.PaymentsProperties;

@Service
public class PaymentService {

    static final String ORDER_ID_UNIQUE_CONSTRAINT = "uq_payments_order_id";

    private final PaymentRepository repository;
    private final PaymentsProperties properties;
    private final Clock clock;

    public PaymentService(PaymentRepository repository, PaymentsProperties properties, Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Creates a PENDING payment, once per orderId.
     * <ul>
     *   <li>No payment for the order yet: store one, {@code created = true}.</li>
     *   <li>Same orderId, amount and currency as the stored one: a retry. Return the stored
     *       payment, {@code created = false}, and store nothing.</li>
     *   <li>Same orderId, different amount or currency: {@link OrderConflictException}.</li>
     * </ul>
     * The optional note is not part of a payment's identity: a retry with another note
     * still counts as the same request and returns the stored payment unchanged.
     * Concurrent creates for one order race on the unique index; the losers read the
     * winner's row and get the same answer as a later retry would.
     */
    public CreateResult create(String orderId, BigDecimal amount, String currency, String note) {
        validate(amount, currency);
        BigDecimal scaledAmount = amount.setScale(2);

        Optional<Payment> existing = repository.findByOrderId(orderId);
        if (existing.isPresent()) {
            return new CreateResult(sameRequestOrConflict(existing.get(), scaledAmount, currency), false);
        }

        Payment payment = new Payment(
                orderId,
                scaledAmount,
                currency,
                PaymentStatus.PENDING,
                Instant.now(clock).truncatedTo(ChronoUnit.MILLIS),
                note);
        try {
            return new CreateResult(repository.saveAndFlush(payment), true);
        } catch (DataIntegrityViolationException e) {
            if (!isOrderIdConflict(e)) {
                throw e;
            }
            // another request stored this order between our read and our insert
            Payment winner = repository.findByOrderId(orderId).orElseThrow(() -> e);
            return new CreateResult(sameRequestOrConflict(winner, scaledAmount, currency), false);
        }
    }

    private static Payment sameRequestOrConflict(Payment existing, BigDecimal amount, String currency) {
        if (existing.getAmount().compareTo(amount) == 0 && existing.getCurrency().equals(currency)) {
            return existing;
        }
        throw new OrderConflictException(existing.getOrderId(), existing.getId());
    }

    @Transactional(readOnly = true)
    public Payment get(long id) {
        return repository.findById(id).orElseThrow(() -> new PaymentNotFoundException(id));
    }

    private void validate(BigDecimal amount, String currency) {
        if (amount.signum() <= 0) {
            throw new PaymentValidationException("amount must be greater than 0");
        }
        // Reject instead of rounding: silently changing a money amount is worse than a 422.
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new PaymentValidationException("amount must have at most 2 decimal places");
        }
        if (!properties.supportedCurrencies().contains(currency)) {
            throw new PaymentValidationException("currency " + currency + " is not supported");
        }
    }

    private static boolean isOrderIdConflict(DataIntegrityViolationException e) {
        return e.getCause() instanceof ConstraintViolationException cve
                && ORDER_ID_UNIQUE_CONSTRAINT.equalsIgnoreCase(cve.getConstraintName());
    }
}
