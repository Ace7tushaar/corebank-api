package com.corebank.test;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.Instant;

@TestConfiguration(proxyBeanMethods = false)
public class SharedTestConfiguration {

	@Bean
	public FlywayMigrationStrategy flywayMigrationStrategy(
		@Value("${spring.datasource.url}") String jdbcUrl
	) {
		if (!jdbcUrl.contains("_test")) {
			throw new IllegalStateException("Refusing to clean a non-test database: " + jdbcUrl);
		}

		return flyway -> {
			flyway.clean();
			flyway.migrate();
		};
	}

	@Bean
	@Primary
	public MutableClock mutableClock() {
		return new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
	}
}
