package com.corebank.transfer;

import com.corebank.ledger.TransactionResponse;

public record TransferResult(TransactionResponse transaction, boolean replayed) {
}
