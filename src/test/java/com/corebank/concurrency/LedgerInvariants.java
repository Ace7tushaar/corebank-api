package com.corebank.concurrency;

import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

final class LedgerInvariants {

	private final JdbcClient jdbcClient;

	LedgerInvariants(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	void assertConsistent(List<Long> accountNumbers, long depositedMoneyPaise, long expectedTransferCount) {
		assertThat(accountNumbers).isNotEmpty();
		assertThat(accountCount(accountNumbers)).isEqualTo(accountNumbers.size());
		assertThat(totalBalance(accountNumbers)).isEqualTo(depositedMoneyPaise);
		assertThat(negativeBalanceCount(accountNumbers)).isZero();
		assertAccountLedgerBalances(accountNumbers);
		assertTransferLedgerEntries(accountNumbers, expectedTransferCount);
	}

	private long accountCount(List<Long> accountNumbers) {
		return jdbcClient.sql("""
				SELECT COUNT(*)
				FROM accounts
				WHERE account_number IN (:accountNumbers)
				""")
			.param("accountNumbers", accountNumbers)
			.query(Long.class)
			.single();
	}

	private long totalBalance(List<Long> accountNumbers) {
		return jdbcClient.sql("""
				SELECT COALESCE(SUM(balance_paise), 0)
				FROM accounts
				WHERE account_number IN (:accountNumbers)
				""")
			.param("accountNumbers", accountNumbers)
			.query(Long.class)
			.single();
	}

	private long negativeBalanceCount(List<Long> accountNumbers) {
		return jdbcClient.sql("""
				SELECT COUNT(*)
				FROM accounts
				WHERE account_number IN (:accountNumbers)
				  AND balance_paise < 0
				""")
			.param("accountNumbers", accountNumbers)
			.query(Long.class)
			.single();
	}

	private void assertAccountLedgerBalances(List<Long> accountNumbers) {
		List<AccountLedgerState> states = jdbcClient.sql("""
				SELECT a.account_number,
				       a.balance_paise,
				       COALESCE(SUM(
				           CASE
				               WHEN le.entry_type IN ('DEPOSIT', 'TRANSFER_IN') THEN le.amount_paise
				               WHEN le.entry_type = 'TRANSFER_OUT' THEN -le.amount_paise
				               ELSE 0
				           END
				       ), 0) AS ledger_balance_paise,
				       (
				           SELECT latest.balance_after_paise
				           FROM ledger_entries latest
				           WHERE latest.account_number = a.account_number
				           ORDER BY latest.id DESC
				           LIMIT 1
				       ) AS latest_balance_after_paise
				FROM accounts a
				LEFT JOIN ledger_entries le ON le.account_number = a.account_number
				WHERE a.account_number IN (:accountNumbers)
				GROUP BY a.account_number, a.balance_paise
				""")
			.param("accountNumbers", accountNumbers)
			.query((resultSet, rowNumber) -> new AccountLedgerState(
				resultSet.getLong("account_number"),
				resultSet.getLong("balance_paise"),
				resultSet.getLong("ledger_balance_paise"),
				(Long) resultSet.getObject("latest_balance_after_paise")
			))
			.list();

		assertThat(states).hasSize(accountNumbers.size());
		for (AccountLedgerState state : states) {
			assertThat(state.balancePaise())
				.as("account %s balance must reconcile with ledger", state.accountNumber())
				.isEqualTo(state.ledgerBalancePaise());
			assertThat(state.latestBalanceAfterPaise())
				.as("account %s latest ledger balance", state.accountNumber())
				.isNotNull()
				.isEqualTo(state.balancePaise());
		}
	}

	private void assertTransferLedgerEntries(List<Long> accountNumbers, long expectedTransferCount) {
		List<TransferLedgerCount> transferCounts = jdbcClient.sql("""
				SELECT bt.id,
				       COUNT(le.id) AS entry_count,
				       COUNT(le.id) FILTER (WHERE le.entry_type = 'TRANSFER_OUT') AS out_count,
				       COUNT(le.id) FILTER (WHERE le.entry_type = 'TRANSFER_IN') AS in_count
				FROM bank_transactions bt
				LEFT JOIN ledger_entries le ON le.transaction_id = bt.id
				WHERE bt.type = 'TRANSFER'
				  AND (
				      bt.account_number IN (:accountNumbers)
				      OR bt.counterparty_account IN (:accountNumbers)
				  )
				GROUP BY bt.id
				""")
			.param("accountNumbers", accountNumbers)
			.query((resultSet, rowNumber) -> new TransferLedgerCount(
				resultSet.getObject("id", java.util.UUID.class),
				resultSet.getLong("entry_count"),
				resultSet.getLong("out_count"),
				resultSet.getLong("in_count")
			))
			.list();

		assertThat(transferCounts.stream().count())
			.as("number of TRANSFER transactions involving accounts %s", accountNumbers)
			.isEqualTo(expectedTransferCount);

		for (TransferLedgerCount count : transferCounts) {
			assertThat(count.entryCount())
				.as("transfer %s ledger entry count", count.transactionId())
				.isEqualTo(2);
			assertThat(count.outCount())
				.as("transfer %s must have one TRANSFER_OUT", count.transactionId())
				.isEqualTo(1);
			assertThat(count.inCount())
				.as("transfer %s must have one TRANSFER_IN", count.transactionId())
				.isEqualTo(1);
		}
	}

	private record AccountLedgerState(
		long accountNumber,
		long balancePaise,
		long ledgerBalancePaise,
		Long latestBalanceAfterPaise
	) {
	}

	private record TransferLedgerCount(
		java.util.UUID transactionId,
		long entryCount,
		long outCount,
		long inCount
	) {
	}
}
