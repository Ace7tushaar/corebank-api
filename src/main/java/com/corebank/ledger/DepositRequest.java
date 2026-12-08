package com.corebank.ledger;

import com.corebank.account.MoneyLimits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;

public record DepositRequest(
	@Positive @Max(value = MoneyLimits.DEPOSIT_MAX, message = "Deposit exceeds the maximum amount")
	long amountPaise
) {
}
