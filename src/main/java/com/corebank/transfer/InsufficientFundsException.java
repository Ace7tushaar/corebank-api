package com.corebank.transfer;

import com.corebank.common.errors.BankException;
import org.springframework.http.HttpStatus;

public class InsufficientFundsException extends BankException {
	public InsufficientFundsException() {
		super(HttpStatus.UNPROCESSABLE_ENTITY, "INSUFFICIENT_FUNDS", "Insufficient funds");
	}
}
