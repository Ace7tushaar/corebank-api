package com.corebank.ledger;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ledger_entries")
public class LedgerEntry {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "account_number", nullable = false)
	private long accountNumber;

	@Column(name = "transaction_id", nullable = false)
	private UUID transactionId;

	@Enumerated(EnumType.STRING)
	@Column(name = "entry_type", nullable = false, length = 20)
	private LedgerEntryType entryType;

	@Column(name = "amount_paise", nullable = false)
	private long amountPaise;

	@Column(name = "balance_after_paise", nullable = false)
	private long balanceAfterPaise;

	@Column(name = "counterparty_account")
	private Long counterpartyAccount;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	protected LedgerEntry() {
	}

	public LedgerEntry(
		long accountNumber,
		UUID transactionId,
		LedgerEntryType entryType,
		long amountPaise,
		long balanceAfterPaise,
		Long counterpartyAccount,
		Instant createdAt
	) {
		this.accountNumber = accountNumber;
		this.transactionId = transactionId;
		this.entryType = entryType;
		this.amountPaise = amountPaise;
		this.balanceAfterPaise = balanceAfterPaise;
		this.counterpartyAccount = counterpartyAccount;
		this.createdAt = createdAt;
	}

	public Long getId() {
		return id;
	}

	public long getAccountNumber() {
		return accountNumber;
	}

	public UUID getTransactionId() {
		return transactionId;
	}

	public LedgerEntryType getEntryType() {
		return entryType;
	}

	public long getAmountPaise() {
		return amountPaise;
	}

	public long getBalanceAfterPaise() {
		return balanceAfterPaise;
	}

	public Long getCounterpartyAccount() {
		return counterpartyAccount;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
