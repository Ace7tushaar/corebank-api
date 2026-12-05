package com.corebank;

import com.corebank.test.AbstractCoreBankTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

class CorebankApplicationTests extends AbstractCoreBankTest {

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void flywayCreatesTheThreeCoreBankTables() {
		Integer tableCount = jdbcTemplate.queryForObject(
			"""
			SELECT COUNT(*)
			FROM information_schema.tables
			WHERE table_schema = 'public'
			  AND table_name IN ('accounts', 'bank_transactions', 'ledger_entries')
			""",
			Integer.class
		);

		assertThat(tableCount).isEqualTo(3);
	}
}
