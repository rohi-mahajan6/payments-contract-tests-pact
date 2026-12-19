# payments-contract-tests-pact

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/readme/banner-dark.svg">
  <img src="docs/readme/banner-light.svg" alt="payments-contract-tests-pact. Two Spring Boot services and consumer-driven contract tests with Pact and a Pact Broker." width="100%">
</picture>

[![Top language](https://img.shields.io/github/languages/top/rohi-mahajan6/payments-contract-tests-pact)](https://github.com/rohi-mahajan6/payments-contract-tests-pact)
[![Pact](https://img.shields.io/badge/Pact-contract%20tests-2D6CDF)](https://docs.pact.io)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-6DB33F?logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-4169E1?logo=postgresql&logoColor=white)](https://www.postgresql.org)
[![Testcontainers](https://img.shields.io/badge/Testcontainers-291A3F?logo=testcontainers&logoColor=white)](https://testcontainers.com)
[![License: MIT](https://img.shields.io/github/license/rohi-mahajan6/payments-contract-tests-pact)](LICENSE)

![Pact Broker matrix for checkout-service and payments-service](docs/readme/pact-matrix.png)

The Pact Broker matrix at http://localhost:9292 after the local run in [Quick start](#quick-start) on 2026-12-19: the pact from `main` (`87cc44b`) verified by payments-service `87cc44b`. Older rows are from earlier local runs against the same broker.

Two Spring Boot services, `checkout-service` (consumer) and `payments-service` (provider, Postgres).
Consumer-driven contract tests with Pact and a Pact Broker block a breaking change to the payments API
before it can be deployed. Four branches with planted changes show what CI blocks and what it lets through.

## Contents

- [Results](#results)
- [Quick start](#quick-start)
- [Run it locally](#run-it-locally)
- [Architecture](#architecture)
- [Why consumer-driven contracts and not only OpenAPI schema validation](#why-consumer-driven-contracts-and-not-only-openapi-schema-validation)
- [Design decisions](#design-decisions)
- [Test inventory](#test-inventory)
- [What I'd add next](#what-id-add-next)
- [License](#license--mit-see-license)

## Results

Each row is one commit run through the same CI workflow. Counts come from the job summaries of the linked runs.

| Branch | Change | Expected | Actual | CI run |
|---|---|---|---|---|
| `main` | Baseline | All jobs pass | All 3 jobs pass. Provider verification 6 of 6. can-i-deploy: yes | [50258293907](https://github.com/rohi-mahajan6/payments-contract-tests-pact/actions/runs/50258293907) |
| `planted/rename-amount-field` | payments-service renames `amount` to `value` in the request and response | Blocked | Blocked. Provider verification: 4 of 6 interactions fail. Integration tests: 17 of 18 fail. can-i-deploy: no | [50260154664](https://github.com/rohi-mahajan6/payments-contract-tests-pact/actions/runs/50260154664) |
| `planted/status-enum-change` | payments-service drops `SETTLED` from its status enum | Blocked | Blocked. Provider verification: 1 of 6 fails ("a request for payment 123"). Integration tests: 18 of 18 pass. can-i-deploy: no | [50260185448](https://github.com/rohi-mahajan6/payments-contract-tests-pact/actions/runs/50260185448) |
| `safe/add-optional-field` | Optional `note` field in the request and response of both services | Passes | All 3 jobs pass. Provider verification 6 of 6. can-i-deploy: yes | [50260210410](https://github.com/rohi-mahajan6/payments-contract-tests-pact/actions/runs/50260210410) |
| `safe/change-createdAt-format` | `createdAt` always has 3 fractional digits (`10:00:00Z` becomes `10:00:00.000Z`) | Passes | All 3 jobs pass. Provider verification 6 of 6. can-i-deploy: yes | [50260230409](https://github.com/rohi-mahajan6/payments-contract-tests-pact/actions/runs/50260230409) |

Notes on the planted runs:

- `status-enum-change` is caught only by the contract. The integration tests use `PENDING` only, so they all pass.
  The provider state for payment 123 stores `SETTLED`, and payments-service can no longer read that row.
- In `rename-amount-field`, the interaction "a request to create a payment with amount 0" passed.
  *Inference from the code, not shown by the run:* after the rename the request has no `value` field, so the 422
  comes from "value must not be null" and the zero check is never reached. The contract matches any 422 with a
  `detail` string, so it passes. See the design decision on 422 reasons below.
- In the same run, 1 of 18 integration tests passed. *Inference:* it is `returns404ForUnknownId`, the only test
  that never reads or sends `amount`. A local run of the branch shows the same result.

![GitHub Actions page of the green CI run on main](docs/readme/ci-run-main.png)

The public page of [run 50262914557](https://github.com/rohi-mahajan6/payments-contract-tests-pact/actions/runs/50262914557) on `main`, commit `87cc44b`: all three jobs green.

![GitHub Actions page of the blocked CI run on planted/rename-amount-field](docs/readme/ci-run-planted.png)

The public page of [run 50260154664](https://github.com/rohi-mahajan6/payments-contract-tests-pact/actions/runs/50260154664) on `planted/rename-amount-field`, commit `60c974d`: blocked, as intended.

## Quick start

The command from [Run it locally](#run-it-locally), with the output I got on a local run (Java 17, Docker running).

1. Unit tests, integration tests, then the contract flow against a local broker.

   ```sh
   ./mvnw -B verify && ./mvnw -B -pl payments-service test -Dtest.groups=integration && ./scripts/contract-check.sh
   ```

   The unit tests report `Tests run: 15`, the integration tests `Tests run: 18`, the consumer pact tests and the provider verification `Tests run: 6` each, all with 0 failures, and can-i-deploy ends with `Computer says yes \o/`. About 80 seconds here, with the images already pulled.

2. Stop the broker.

   ```sh
   docker compose down
   ```

## Run it locally

Needs Java 17 and Docker. One command runs unit tests, integration tests and the full contract flow
(consumer tests, publish to a local broker, provider verification, can-i-deploy):

```sh
./mvnw -B verify && ./mvnw -B -pl payments-service test -Dtest.groups=integration && ./scripts/contract-check.sh
```

The broker UI is at http://localhost:9292 while it runs. `docker compose down` stops it.

[![ci](https://github.com/rohi-mahajan6/payments-contract-tests-pact/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/rohi-mahajan6/payments-contract-tests-pact/actions/workflows/ci.yml)

## Architecture

```mermaid
flowchart LR
    caller([caller]) -->|POST /checkout| checkout[checkout-service<br/>consumer]
    checkout -->|POST /payments<br/>GET /payments/id| payments[payments-service<br/>provider]
    payments --> pdb[(Postgres<br/>payments)]

    subgraph ci ["GitHub Actions job: contract"]
        direction LR
        ct[2. consumer pact tests] -->|publish pact| broker[(Pact Broker<br/>+ Postgres<br/>docker compose)]
        broker -->|pacts for main<br/>and same branch| pv[3. provider verification]
        pv -->|publish results| broker
        broker --> cid{4. can-i-deploy<br/>payments-service}
    end

    checkout -.->|tested by| ct
    payments -.->|tested by| pv
```

CI has three jobs: `1. Build and unit tests`, `Integration tests (Testcontainers)`, and
`2-4. Contract tests and can-i-deploy`. The last two run after the first. Each job writes a test summary
and fails if it ran 0 tests.

### API in short

| Call | Result |
|---|---|
| `POST /payments` with a new `orderId` | 201, `Location: /payments/{id}`, status `PENDING` |
| Same `orderId`, same amount and currency | 200 with the stored payment. No new row |
| Same `orderId`, different amount or currency | 409 problem+json with the existing `paymentId` |
| Amount <= 0, more than 2 decimal places, or unsupported currency | 422 problem+json |
| `GET /payments/{id}` unknown id | 404 problem+json |

checkout-service passes 201 and 200 through to its caller, turns a 409 into its own 409 ("Order already paid")
with the existing `paymentId`, and returns 502 for other upstream failures.

## Why consumer-driven contracts and not only OpenAPI schema validation

Schema validation checks the provider against its own spec. If the spec and the code change together,
the check still passes, even when a consumer breaks.

A Pact contract is written by the consumer and lists only what that consumer sends and reads. The provider is
verified against that list. checkout reads `id`, `amount`, `currency` and `status`, so renaming `amount` fails
verification. checkout does not read `createdAt` or `note`, so changing those passes. The two safe branches
show this.

## Design decisions

**Response matchers list only the fields checkout reads.** Responses use type and regex matchers
(`integerType`, `decimalType`, `[A-Z]{3}`, `PENDING|SETTLED|FAILED`). The provider can add fields or change
ones checkout ignores. Request bodies are exact, so checkout leaves out a null `note` to keep matching the pact.

**The 422 interaction checks the status, not the reason.** It matches any 422 with a `detail` string.
Matching the exact text would tie the contract to error wording that payments-service should be free to change.
The cost showed up on `planted/rename-amount-field`: the zero-amount interaction passed because the request
failed for a different reason (see the notes under Results). The zero-amount rule itself is covered by the
integration test `rejectsInvalidAmountOrCurrencyWith422`.

**Creating a payment is idempotent per `orderId`.** A retry with the same amount and currency gets 200 and the
stored payment. A different amount or currency gets 409 with the existing `paymentId`. Concurrent identical
creates race on the unique index on `order_id`. Each loser reads the winner's row and gets 200.
`concurrentIdenticalCreatesStoreOnePaymentAndReplayItToTheRest` sends 10 at once and expects one 201,
nine 200s with the same id, and one row.

**Provider states write rows with SQL.** Each state deletes and inserts its own rows with fixed ids
(123, 2001) through `JdbcTemplate`. The states do not go through the API, so a broken create endpoint
cannot break setup for an unrelated interaction.

**can-i-deploy checks against the same branch's pact only.** In CI the Pact Broker is ephemeral: it starts
empty in every run and is thrown away afterwards. Nothing is ever recorded as deployed to production in it.
So the gate asks "is this payments-service version compatible with checkout-service's pact from the same
branch?" In this setup that adds little beyond provider verification itself, which already fails the build
when the pact is broken. In a real team, with a long-lived broker, can-i-deploy would check against the
consumer versions recorded as deployed to production (`--to-environment production`), and each deploy would
be recorded with `record-deployment`.

## Test inventory

Counts from the job summaries of [run 50258293907](https://github.com/rohi-mahajan6/payments-contract-tests-pact/actions/runs/50258293907) on `main`.

| Layer | Count | Where |
|---|---:|---|
| Unit | 15 | `PaymentsClientTest` (status and error mapping in the payments client), `CheckoutControllerTest` (what checkout's caller gets for 201, 200, 409 and upstream failure) |
| Integration (RestAssured, Testcontainers Postgres) | 18 | `PaymentsApiIntegrationTest`: create and fetch, 404, 422 cases, `10.10` stays `10.10`, replay, 409, concurrent creates |
| Consumer pact | 6 | `PaymentsClientPactTest`: create, get, 422 for amount 0, 404, idempotent replay, conflict |
| Provider verification | 6 interactions | `PaymentsProviderPactTest`, against the pact in the broker |

Tests are split by JUnit tag. `./mvnw verify` runs unit tests only. `-Dtest.groups=integration` and
`-Dtest.groups=pact` select the other suites; both need Docker.

## What I'd add next

- A long-lived broker, `record-deployment` on deploy, and can-i-deploy against `--to-environment production`.
- Pending and WIP pacts, so a new consumer interaction does not fail provider builds on `main` before the
  provider supports it.
- A broker webhook that runs provider verification when a consumer publishes a changed pact.

## License — MIT. See LICENSE.
