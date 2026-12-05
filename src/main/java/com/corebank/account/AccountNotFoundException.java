package com.corebank.account;

import com.corebank.common.errors.BankException;
import org.springframework.http.HttpStatus;

public class AccountNotFoundException extends BankException {
	public AccountNotFoundException(long accountNumber) {
		super(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND",
			"Account " + accountNumber + " was not found");
	}
}
