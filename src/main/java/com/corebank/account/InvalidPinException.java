package com.corebank.account;

import com.corebank.common.errors.BankException;
import org.springframework.http.HttpStatus;

import java.util.Map;

public class InvalidPinException extends BankException {
	public InvalidPinException(int remainingAttempts) {
		super(HttpStatus.UNAUTHORIZED, "INVALID_PIN", "Invalid PIN",
			Map.of("remainingAttempts", remainingAttempts));
	}
}
