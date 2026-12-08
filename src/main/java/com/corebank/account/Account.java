package com.corebank.account;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Duration;
import java.time.Instant;

@Entity
@Table(name = "accounts")
public class Account {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "account_number")
	private Long accountNumber;

	@Column(name = "holder_name", nullable = false, length = 100)
	private String holderName;

	@Column(name = "pin_hash", nullable = false, length = 100)
	private String pinHash;

	@Column(name = "balance_paise", nullable = false)
	private long balancePaise;

	@Column(name = "failed_pin_attempts", nullable = false)
	private int failedPinAttempts;

	@Column(name = "locked_until")
	private Instant lockedUntil;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	protected Account() {
	}

	public Account(String holderName, String pinHash, Instant createdAt) {
		this.holderName = holderName;
		this.pinHash = pinHash;
		this.balancePaise = 0;
		this.failedPinAttempts = 0;
		this.createdAt = createdAt;
	}

	public void credit(long amountPaise) {
		if (amountPaise < 1) {
			throw new IllegalArgumentException("Amount must be positive");
		}
		long result = Math.addExact(balancePaise, amountPaise);
		balancePaise = result;
	}

	public void debit(long amountPaise) {
		if (amountPaise < 1) {
			throw new IllegalArgumentException("Amount must be positive");
		}
		long result = Math.subtractExact(balancePaise, amountPaise);
		if (result < 0) {
			throw new IllegalArgumentException("Insufficient funds");
		}
		balancePaise = result;
	}

	public boolean isLockedAt(Instant now) {
		return lockedUntil != null && now.isBefore(lockedUntil);
	}

	public void registerFailedPin(int maxAttempts, Duration lockDuration, Instant now) {
		failedPinAttempts = failedPinAttempts + 1;
		if (failedPinAttempts >= maxAttempts) {
			lockedUntil = now.plus(lockDuration);
		}
	}

	public void clearPinFailures() {
		if (failedPinAttempts != 0) {
			failedPinAttempts = 0;
		}
		if (lockedUntil != null) {
			lockedUntil = null;
		}
	}

	public Long getAccountNumber() {
		return accountNumber;
	}

	public String getHolderName() {
		return holderName;
	}

	public String getPinHash() {
		return pinHash;
	}

	public long getBalancePaise() {
		return balancePaise;
	}

	public int getFailedPinAttempts() {
		return failedPinAttempts;
	}

	public Instant getLockedUntil() {
		return lockedUntil;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	@Override
	public String toString() {
		return "Account{accountNumber=" + accountNumber
			+ ", holderName=" + holderName
			+ ", balancePaise=" + balancePaise
			+ ", failedPinAttempts=" + failedPinAttempts
			+ ", lockedUntil=" + lockedUntil
			+ ", createdAt=" + createdAt + '}';
	}
}
