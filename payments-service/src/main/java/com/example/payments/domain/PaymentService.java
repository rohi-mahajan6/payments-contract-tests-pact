package com.example.payments.domain;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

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
     * Creates a PENDING payment. A second create for the same orderId is rejected with
     * {@link DuplicateOrderException}, also when two requests race: the unique index decides.
     */
    public Payment create(String orderId, BigDecimal amount, String currency) {
        validate(amount, currency);
        Payment payment = new Payment(
                orderId,
                amount.setScale(2),
                currency,
                PaymentStatus.PENDING,
                Instant.now(clock).truncatedTo(ChronoUnit.MILLIS));
        try {
            return repository.saveAndFlush(payment);
        } catch (DataIntegrityViolationException e) {
            if (isOrderIdConflict(e)) {
                throw new DuplicateOrderException(orderId);
            }
            throw e;
        }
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
