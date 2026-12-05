package com.corebank.account;

import java.time.Instant;

public record AccountResponse(
	Long accountNumber,
	String holderName,
	long balancePaise,
	Instant createdAt
) {
}
