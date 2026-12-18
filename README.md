# payments-contract-tests-pact

Consumer-driven contract tests between two Spring Boot services, with a Pact Broker:
`checkout-service` (consumer) calls `payments-service` (provider, Postgres).

> The full README (setup, how to run each suite, CI) is still to be written. This page
> currently records the design decisions only.

## Design decisions

**Provider verification uses `au.com.dius.pact.provider:spring6`.**
The older `junit5spring` module is built for Spring 5. This project is on Spring Boot 3 (Spring 6).

**An amount with more than 2 decimal places is rejected with 422, not rounded.**
Silently changing a money amount is worse than refusing it. `10.1` is accepted and stored as `10.10`.

**Creating a payment is idempotent per orderId.**
- First create for an orderId: `201 Created` with a `Location` header.
- Same orderId, same amount and same currency again: `200 OK` with the payment stored the
  first time. No new row is written. `10`, `10.0` and `10.00` count as the same amount.
- Same orderId, different amount or currency: `409 Conflict` (problem+json) with the
  existing `paymentId` and `orderId` in the body. The stored payment is not changed.
- Concurrent identical creates race on the unique index on `order_id`. The winner gets 201,
  and every other request reads the winner's row and gets 200 with the same id.

checkout-service treats both 201 and 200 as success. It passes them through to its caller:
201 for a new payment, 200 for a retry. A 409 from payments-service becomes a `409 Conflict`
for checkout's caller ("Order already paid") with the existing `paymentId`. It is not a 502,
because nothing failed upstream: the caller sent a request that conflicts with an earlier one.

**can-i-deploy checks against the same branch's pact only.**
In CI the Pact Broker is ephemeral: it starts empty in every run and is thrown away afterwards.
Nothing is ever recorded as deployed to production in it. So the gate asks "is this
payments-service version compatible with checkout-service's pact from the same branch?"
In this setup that adds little beyond provider verification itself, which already fails
the build when the pact is broken. In a real team, with a long-lived broker, can-i-deploy
would check against the consumer versions recorded as deployed to production
(`--to-environment production`), and each deploy would be recorded with `record-deployment`.
