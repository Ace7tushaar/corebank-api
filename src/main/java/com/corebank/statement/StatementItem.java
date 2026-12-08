package com.corebank.statement;

import com.corebank.ledger.LedgerEntry;
import com.corebank.ledger.LedgerEntryType;

import java.time.Instant;
import java.util.UUID;

public record StatementItem(
	long entryId,
	LedgerEntryType entryType,
	long amountPaise,
	long balanceAfterPaise,
	Long counterpartyAccount,
	UUID transactionId,
	Instant createdAt
) {
	public static StatementItem from(LedgerEntry entry) {
		return new StatementItem(
			entry.getId(),
			entry.getEntryType(),
			entry.getAmountPaise(),
			entry.getBalanceAfterPaise(),
			entry.getCounterpartyAccount(),
			entry.getTransactionId(),
			entry.getCreatedAt()
		);
	}
}
