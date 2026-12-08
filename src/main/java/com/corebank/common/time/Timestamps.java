package com.corebank.common.time;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

public final class Timestamps {
	private Timestamps() {
	}

	public static Instant nowMicros(Clock clock) {
		// PostgreSQL TIMESTAMPTZ stores microseconds, so truncate before responding.
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}
}
