package com.corebank.transfer;

import com.corebank.account.MoneyLimits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

public record TransferRequest(
	@Positive(message = "must be a valid account number")
	long fromAccount,
	@Positive(message = "must be a valid account number")
	long toAccount,
	@Positive @Max(value = MoneyLimits.TRANSFER_MAX, message = "Transfer exceeds the maximum amount")
	long amountPaise,
	@NotNull @Pattern(regexp = "\\d{4,6}", message = "PIN must contain 4 to 6 digits")
	String pin
) {
	@Override
	public String toString() {
		return "TransferRequest{fromAccount=" + fromAccount
			+ ", toAccount=" + toAccount
			+ ", amountPaise=" + amountPaise
			+ ", pin=****}";
	}
}
