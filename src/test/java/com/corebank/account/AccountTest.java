package com.corebank.account;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountTest {

	@Test
	void creditAndDebitUpdateBalanceWithoutChangingItOnFailure() {
		Account account = new Account("Test", "hash", Instant.parse("2026-01-01T00:00:00Z"));
		account.credit(10_000);
		account.debit(2_500);

		assertThat(account.getBalancePaise()).isEqualTo(7_500);
		assertThatThrownBy(() -> account.debit(7_501))
			.isInstanceOf(IllegalArgumentException.class);
		assertThat(account.getBalancePaise()).isEqualTo(7_500);
	}

	@Test
	void creditAndDebitRejectOverflowAndNonPositiveAmounts() {
		Account account = new Account("Test", "hash", Instant.parse("2026-01-01T00:00:00Z"));
		account.credit(Long.MAX_VALUE - 1);

		assertThatThrownBy(() -> account.credit(2))
			.isInstanceOf(ArithmeticException.class);
		assertThatThrownBy(() -> account.debit(0))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void pinFailuresLockAtMaximumAttemptsAndSuccessfulResetClearsFailures() {
		Instant now = Instant.parse("2026-01-01T00:00:00Z");
		Account account = new Account("Test", "hash", now);

		for (int attempt = 1; attempt < 5; attempt++) {
			account.registerFailedPin(5, Duration.ofMinutes(15), now);
		}

		assertThat(account.getFailedPinAttempts()).isEqualTo(4);
		assertThat(account.getLockedUntil()).isNull();

		account.registerFailedPin(5, Duration.ofMinutes(15), now);
		assertThat(account.getFailedPinAttempts()).isEqualTo(5);
		assertThat(account.getLockedUntil()).isEqualTo(now.plusSeconds(15 * 60));

		account.clearPinFailures();
		assertThat(account.getFailedPinAttempts()).isZero();
		assertThat(account.getLockedUntil()).isNull();
	}

	@Test
	void pinCreateRequestMasksPinInToString() {
		CreateAccountRequest request = new CreateAccountRequest("Alice", "1234");

		assertThat(request.toString()).doesNotContain("1234").contains("****");
	}

	@Test
	void pinHashIsStoredAndPinIsNotExposedByAccountToString() {
		Account account = new Account("Alice", "$2a$test-pin-hash", Instant.parse("2026-01-01T00:00:00Z"));

		assertThat(account.getPinHash()).isEqualTo("$2a$test-pin-hash");
		assertThat(account.toString()).doesNotContain("$2a$test-pin-hash");
	}
}
