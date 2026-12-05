CREATE TABLE accounts (
  account_number      BIGINT GENERATED ALWAYS AS IDENTITY (START WITH 100000000001) PRIMARY KEY,
  holder_name         VARCHAR(100) NOT NULL,
  pin_hash            VARCHAR(100) NOT NULL,
  balance_paise       BIGINT NOT NULL DEFAULT 0 CHECK (balance_paise >= 0),
  failed_pin_attempts INT NOT NULL DEFAULT 0 CHECK (failed_pin_attempts >= 0),
  locked_until        TIMESTAMPTZ,
  created_at          TIMESTAMPTZ NOT NULL
);

CREATE TABLE bank_transactions (
  id                   UUID PRIMARY KEY,
  type                 VARCHAR(20) NOT NULL CHECK (type IN ('DEPOSIT','TRANSFER')),
  account_number       BIGINT NOT NULL REFERENCES accounts(account_number),
  counterparty_account BIGINT REFERENCES accounts(account_number),
  amount_paise         BIGINT NOT NULL CHECK (amount_paise > 0),
  idempotency_key      VARCHAR(64) NOT NULL,
  created_at           TIMESTAMPTZ NOT NULL,
  CONSTRAINT uq_txn_account_idem UNIQUE (account_number, idempotency_key),
  CONSTRAINT chk_txn_shape CHECK (
    (type = 'DEPOSIT'  AND counterparty_account IS NULL) OR
    (type = 'TRANSFER' AND counterparty_account IS NOT NULL AND counterparty_account <> account_number))
);

CREATE TABLE ledger_entries (
  id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  account_number       BIGINT NOT NULL REFERENCES accounts(account_number),
  transaction_id       UUID NOT NULL REFERENCES bank_transactions(id),
  entry_type           VARCHAR(20) NOT NULL CHECK (entry_type IN ('DEPOSIT','TRANSFER_OUT','TRANSFER_IN')),
  amount_paise         BIGINT NOT NULL CHECK (amount_paise > 0),
  balance_after_paise  BIGINT NOT NULL CHECK (balance_after_paise >= 0),
  counterparty_account BIGINT,
  created_at           TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_ledger_account_id_desc ON ledger_entries (account_number, id DESC);
