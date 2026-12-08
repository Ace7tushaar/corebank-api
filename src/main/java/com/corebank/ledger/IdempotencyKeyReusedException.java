package com.corebank.ledger;

import com.corebank.common.errors.BankException;
import org.springframework.http.HttpStatus;

public class IdempotencyKeyReusedException extends BankException {
	public IdempotencyKeyReusedException() {
		super(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED",
			"Idempotency-Key was already used with a different request");
	}
}
