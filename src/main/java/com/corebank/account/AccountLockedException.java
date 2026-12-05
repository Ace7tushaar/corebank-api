package com.corebank.account;

import com.corebank.common.errors.BankException;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.Map;

public class AccountLockedException extends BankException {
	public AccountLockedException(Instant lockedUntil) {
		super(HttpStatus.LOCKED, "ACCOUNT_LOCKED", "Account is locked",
			Map.of("lockedUntil", lockedUntil));
	}
}
