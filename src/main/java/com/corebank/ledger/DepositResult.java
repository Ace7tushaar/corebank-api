package com.corebank.ledger;

public record DepositResult(TransactionResponse transaction, boolean replayed) {
}
