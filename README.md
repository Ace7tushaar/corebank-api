# CoreBank API
![CI](https://github.com/Ace7tushaar/corebank-api/actions/workflows/ci.yml/badge.svg)

CoreBank is a small banking REST API focused on safe concurrent money movement.
It demonstrates account funding, transfers, idempotent retries, and ledger-backed
statements using a real PostgreSQL database.

## Features

- Stores money as integer paise; no floating-point arithmetic is used.
- Transfers lock both account rows in ascending account-number order to prevent
  lock-order cycles between opposite-direction transfers.
- Supports account-scoped `Idempotency-Key` values for deposits and transfers.
- Records deposits and transfers in an append-only ledger.
- Hashes PINs with BCrypt and locks accounts after repeated incorrect PINs.
- Provides keyset-paginated account statements.
- Returns RFC 7807 Problem Details for API errors, with a stable `code` property.
- Includes a real-PostgreSQL concurrency suite that checks money and ledger
  invariants under concurrent transfers.

## Technology

- Java 21
- Spring Boot 4.2.0
- Spring Data JPA and Hibernate
- PostgreSQL 17
- Flyway database migrations
- BCrypt through `spring-security-crypto`
- JUnit 5, AssertJ, and MockMvc

Deliberately not used: Docker, Lombok, H2, or JWT.

## Architecture

The controllers handle HTTP and validation; services implement transaction
boundaries and banking rules; repositories access PostgreSQL.

```mermaid
flowchart LR
    Client --> Controllers
    Controllers --> Services
    Services --> Repositories
    Repositories --> PostgreSQL
```

The following ER diagram reflects the tables and foreign keys in
[`V1__init.sql`](src/main/resources/db/migration/V1__init.sql).

```mermaid
erDiagram
    accounts {
        BIGINT account_number PK
        VARCHAR holder_name
        VARCHAR pin_hash
        BIGINT balance_paise
        INT failed_pin_attempts
        TIMESTAMPTZ locked_until
        TIMESTAMPTZ created_at
    }
    bank_transactions {
        UUID id PK
        VARCHAR type
        BIGINT account_number FK
        BIGINT counterparty_account FK
        BIGINT amount_paise
        VARCHAR idempotency_key
        TIMESTAMPTZ created_at
    }
    ledger_entries {
        BIGINT id PK
        BIGINT account_number FK
        UUID transaction_id FK
        VARCHAR entry_type
        BIGINT amount_paise
        BIGINT balance_after_paise
        BIGINT counterparty_account
        TIMESTAMPTZ created_at
    }
    accounts ||--o{ bank_transactions : source
    accounts o|--o{ bank_transactions : counterparty
    accounts ||--o{ ledger_entries : owns
    bank_transactions ||--o{ ledger_entries : records
```

## How a transfer works

`TransferService` performs these steps inside a database transaction:

1. Validate the request; reject a transfer to the same account.
2. Lock both account rows, reading them in ascending account-number order.
3. Check the source account PIN and its lockout state.
4. Look up the idempotency key scoped to the source account. Return the prior
   transaction for a matching request, or reject a mismatched reuse.
5. Check that the source has enough funds.
6. Debit the source and credit the destination.
7. Save the transfer transaction, then append its `TRANSFER_OUT` and
   `TRANSFER_IN` ledger entries.

The row locks are `SELECT ... FOR NO KEY UPDATE` (Hibernate
`PESSIMISTIC_WRITE` on PostgreSQL) and are held until commit. Concurrent
requests with the same `Idempotency-Key` queue on the source row; the second
request sees the committed transaction and replays it.

## Run locally

Install PostgreSQL 17 and make sure its service is running. From the repository
root, create the local development role and databases in PowerShell:

```powershell
psql -U postgres -h localhost -f scripts/create-databases.sql
```

The script creates `corebank` and `corebank_test`, owned by the `corebank` role.
Its password, `corebank`, is a local-development placeholder only; do not use
it outside a local development environment.

Start the application against the `corebank` database:

```powershell
.\mvnw.cmd spring-boot:run
```

Run the test suite against `corebank_test` (the PostgreSQL service must remain
running):

```powershell
.\mvnw.cmd clean verify
```

Flyway applies the schema migration on application and test startup. Defaults
can be overridden with `DB_URL`, `DB_USER`, and `DB_PASSWORD` for the
application, and `DB_TEST_URL`, `DB_TEST_USER`, and `DB_TEST_PASSWORD` for
tests.

## API reference

All paths are under `/api/v1`. Deposits and transfers require an
`Idempotency-Key` header containing 8-64 letters, digits, underscores, or
hyphens. Replays return `200`; first-time writes return `201`.

| Method | Path | Purpose | Success | Error statuses and codes |
|---|---|---|---|---|
| POST | `/accounts` | Create an account with a holder name and 4-6 digit PIN | `201` | `400 VALIDATION_ERROR` |
| GET | `/accounts/{accountNumber}` | Read account details and balance | `200` | `400 VALIDATION_ERROR`, `404 ACCOUNT_NOT_FOUND` |
| POST | `/accounts/{accountNumber}/deposits` | Add demo funds using an idempotency key | `201`; replay `200` | `400 VALIDATION_ERROR`, `404 ACCOUNT_NOT_FOUND`, `409 IDEMPOTENCY_KEY_REUSED` or `CONCURRENT_UPDATE` |
| POST | `/transfers` | Transfer paise between two accounts | `201`; replay `200` | `400 VALIDATION_ERROR` or `SAME_ACCOUNT`, `401 INVALID_PIN`, `404 ACCOUNT_NOT_FOUND`, `409 IDEMPOTENCY_KEY_REUSED` or `CONCURRENT_UPDATE`, `422 INSUFFICIENT_FUNDS`, `423 ACCOUNT_LOCKED` |
| GET | `/accounts/{accountNumber}/statement` | Read a ledger statement page | `200` | `400 VALIDATION_ERROR`, `404 ACCOUNT_NOT_FOUND` |

Error responses use RFC 7807 Problem Details and include one of these codes:

- `VALIDATION_ERROR`
- `SAME_ACCOUNT`
- `INVALID_PIN`
- `ACCOUNT_NOT_FOUND`
- `IDEMPOTENCY_KEY_REUSED`
- `CONCURRENT_UPDATE`
- `INSUFFICIENT_FUNDS`
- `ACCOUNT_LOCKED`
- `INTERNAL_ERROR`

See [`requests.http`](requests.http) for a runnable REST Client example flow.

### Request and response details

| Endpoint | Request body / parameters | Response fields |
|---|---|---|
| `POST /accounts` | `{"holderName":"...","pin":"1234"}` | `accountNumber`, `holderName`, `balancePaise`, `createdAt` |
| `GET /accounts/{accountNumber}` | No body | `accountNumber`, `holderName`, `balancePaise`, `createdAt` |
| `POST /accounts/{accountNumber}/deposits` | `{"amountPaise":100}`; requires `Idempotency-Key` | Transaction fields below |
| `POST /transfers` | `{"fromAccount":1,"toAccount":2,"amountPaise":100,"pin":"1234"}`; requires `Idempotency-Key` | Transaction fields below |
| `GET /accounts/{accountNumber}/statement` | `limit` defaults to 20 and must be 1-100; optional `cursor` must be positive | `accountNumber`, `items`, `nextCursor`, `hasMore` |

Both deposit and transfer amounts must be at least 1 paise. Deposits are capped
at `100_000_000` paise and transfers at `20_000_000` paise. The idempotency
header must contain 8-64 letters, digits, underscores, or hyphens.

A transaction response contains `transactionId`, `type`, `accountNumber`,
`counterpartyAccount`, `amountPaise`, and `createdAt`. Each statement item
contains `entryId`, `entryType`, `amountPaise`, `balanceAfterPaise`,
`counterpartyAccount`, `transactionId`, and `createdAt`.

## Testing

The current suite contains 64 tests, including the T1-T5 real-PostgreSQL
concurrency suite. The concurrency tests call services directly and use
independent accounts for each case.

CI runs the full suite on every push to `main` and pull request against a
PostgreSQL 17 service container.

- **T1:** Opposite-direction transfers preserve balances and ledger consistency
  under contention.
- **T2:** Concurrent transfers across many accounts, including a three-account
  ring, preserve money and ledger invariants.
- **T3:** Concurrent requests with the same idempotency key create one transfer
  and debit the source once.
- **T4:** An overdraft race allows only the transfers covered by the available
  source balance.
- **T5:** Concurrent wrong PINs persist the lockout count and leave balances
  unchanged.

The suite checks that the scoped accounts' total balance equals money deposited,
that no account balance is negative, and that each balance reconciles with its
deposit and transfer ledger entries. It also checks that the latest ledger
balance matches the account balance and each transfer has exactly one outgoing
and one incoming entry.

### Verified by breaking it

Removing the ascending lock order made PostgreSQL report `deadlock detected`,
and the opposite-direction test timed out in all five repetitions (about
340 seconds); with the ordering restored, it passed in about 22 seconds.
Disabling the idempotency lookup made the same-key race test fail.

## Design decisions & trade-offs

- **Integer paise instead of `BigDecimal`:** All API amounts and stored money
  are whole paise in `long`/`BIGINT`, avoiding fractional-paise rounding. The
  API does not perform currency conversion.
- **Pessimistic instead of optimistic locking:** Transfers lock both account
  rows while checking and changing balances. This makes the funds check and
  debit/credit atomic under contention, at the cost of holding database locks
  during the operation.
- **Idempotency lookup after the row lock:** The source row serializes requests
  for that account/key before they check for an existing transaction. A retry
  still finds and returns the original transaction even if its balance is now
  too low for a second debit.
- **`noRollbackFor`, not `REQUIRES_NEW`:** A wrong PIN must persist the
  failed-attempt counter even though the request returns an error, so the
  transfer method uses
  `@Transactional(noRollbackFor = {InvalidPinException, AccountLockedException})`.
  `REQUIRES_NEW` would need a second database connection and wait for the row
  lock still held by the first transaction, blocking itself.
- **Keyset instead of offset pagination:** Statement pages use descending
  ledger IDs and a cursor (`id < cursor`). Newer inserts do not shift the
  cursor boundary or cause already-read entries to be repeated on later pages.
  Entry IDs for one account are in commit order because every write to that
  account happens under its row lock.
- **Microsecond timestamps:** PostgreSQL `TIMESTAMPTZ` stores microsecond
  precision, so timestamps are truncated before persistence and before the
  first response. A replay can then return a byte-identical timestamp value.
- **Real PostgreSQL instead of H2:** PostgreSQL exercises the production
  database's locking, transaction, schema, and timestamp behavior; H2 would
  not faithfully validate these database-specific properties.

## Limitations & next steps

- There is no customer authentication. Account creation, account reads,
  deposits, transfers, and statements are open endpoints.
- The deposit endpoint is a demo funding helper, not a production payment rail.
- There is no PIN-change endpoint.
- BCrypt verification runs while the source account row lock is held.
- A correct PIN followed by insufficient funds does not reset a prior failed
  PIN-attempt counter: the insufficient-funds exception rolls back that
  transaction.
- Any `DataIntegrityViolationException` is currently reported as
  `409 CONCURRENT_UPDATE`, including integrity violations that may not be
  transient concurrency conflicts.
- The API supports one paise-denominated currency and runs as a single node.
- There is no rate limiting.
- Possible next steps include customer JWT authentication, rate limiting,
  outbox events, and a reconciliation job.

## Project structure

- `account`: account entity, account creation and reads, PIN state, and account API.
- `common`: shared configuration, timestamp precision, and API error handling.
- `ledger`: deposits, transactions, ledger entities, and repository access.
- `statement`: read-only statement service, response DTOs, and endpoint.
- `transfer`: transfer validation, locking and funds logic, and endpoint.
