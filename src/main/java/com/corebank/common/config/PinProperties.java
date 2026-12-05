package com.corebank.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "pin")
public record PinProperties(
	int maxAttempts,
	int lockMinutes,
	int bcryptStrength
) {
}
