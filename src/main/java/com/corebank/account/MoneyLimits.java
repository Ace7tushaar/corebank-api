package com.corebank.account;

public final class MoneyLimits {
	private MoneyLimits() {
	}

	public static final long AMOUNT_MIN = 1;
	public static final long DEPOSIT_MAX = 100_000_000L;
	public static final long TRANSFER_MAX = 20_000_000L;
}
