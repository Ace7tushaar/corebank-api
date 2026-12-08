package com.corebank.transfer;

import com.corebank.common.errors.BankException;
import org.springframework.http.HttpStatus;

public class SameAccountException extends BankException {
	public SameAccountException() {
		super(HttpStatus.BAD_REQUEST, "SAME_ACCOUNT", "Source and destination accounts must differ");
	}
}
