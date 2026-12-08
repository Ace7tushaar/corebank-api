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
@Table(name = "bank_transactions")
public class BankTransaction {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Enumerated(EnumType.STRING)
	@Column(name = "type", nullable = false, length = 20)
	private BankTransactionType type;

	@Column(name = "account_number", nullable = false)
	private long accountNumber;

	@Column(name = "counterparty_account")
	private Long counterpartyAccount;

	@Column(name = "amount_paise", nullable = false)
	private long amountPaise;

	@Column(name = "idempotency_key", nullable = false, length = 64)
	private String idempotencyKey;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	protected BankTransaction() {
	}

	public BankTransaction(
		BankTransactionType type,
		long accountNumber,
		Long counterpartyAccount,
		long amountPaise,
		String idempotencyKey,
		Instant createdAt
	) {
		this.type = type;
		this.accountNumber = accountNumber;
		this.counterpartyAccount = counterpartyAccount;
		this.amountPaise = amountPaise;
		this.idempotencyKey = idempotencyKey;
		this.createdAt = createdAt;
	}

	public UUID getId() {
		return id;
	}

	public BankTransactionType getType() {
		return type;
	}

	public long getAccountNumber() {
		return accountNumber;
	}

	public Long getCounterpartyAccount() {
		return counterpartyAccount;
	}

	public long getAmountPaise() {
		return amountPaise;
	}

	public String getIdempotencyKey() {
		return idempotencyKey;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
