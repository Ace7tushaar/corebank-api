package com.corebank.ledger;

import java.time.Instant;
import java.util.UUID;

public record TransactionResponse(
	UUID transactionId,
	BankTransactionType type,
	long accountNumber,
	Long counterpartyAccount,
	long amountPaise,
	Instant createdAt
) {
	public static TransactionResponse from(BankTransaction transaction) {
		return new TransactionResponse(
			transaction.getId(),
			transaction.getType(),
			transaction.getAccountNumber(),
			transaction.getCounterpartyAccount(),
			transaction.getAmountPaise(),
			transaction.getCreatedAt()
		);
	}
}
