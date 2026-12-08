package com.corebank.ledger;

import com.corebank.account.AccountResponse;
import com.corebank.account.AccountService;
import com.corebank.account.CreateAccountRequest;
import com.corebank.test.AbstractCoreBankTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

class DepositConcurrencyTest extends AbstractCoreBankTest {

	@Autowired
	private AccountService accountService;

	@Autowired
	private DepositService depositService;

	@Autowired
	private BankTransactionRepository transactionRepository;

	@Autowired
	private LedgerEntryRepository ledgerEntryRepository;

	@Test
	@Timeout(60)
	void concurrentSameKeyDepositsCreateOneTransactionAndCreditOnce() throws Exception {
		AccountResponse account = accountService.create(new CreateAccountRequest("Concurrent deposit", "1234"));
		int callers = 20;
		CountDownLatch ready = new CountDownLatch(callers);
		CountDownLatch start = new CountDownLatch(1);
		var executor = Executors.newFixedThreadPool(callers);
		try {
			List<java.util.concurrent.Future<DepositResult>> futures = new ArrayList<>();
			for (int index = 0; index < callers; index++) {
				futures.add(executor.submit(() -> {
					ready.countDown();
					if (!start.await(10, TimeUnit.SECONDS)) {
						throw new IllegalStateException("Start gate timed out");
					}
					return depositService.deposit(account.accountNumber(), "concurrent-key-01", 7500);
				}));
			}

			assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
			start.countDown();
			List<DepositResult> results = new ArrayList<>();
			for (var future : futures) {
				results.add(future.get(30, TimeUnit.SECONDS));
			}

			assertThat(results).hasSize(callers);
			assertThat(results.stream().map(result -> result.transaction().transactionId()).distinct())
				.hasSize(1);
			assertThat(results.stream().filter(result -> !result.replayed())).hasSize(1);
			assertThat(transactionRepository.countByAccountNumberAndIdempotencyKey(
				account.accountNumber(), "concurrent-key-01")).isEqualTo(1);
			assertThat(ledgerEntryRepository.countByAccountNumber(account.accountNumber())).isEqualTo(1);
			assertThat(accountService.get(account.accountNumber()).balancePaise()).isEqualTo(7500);
		} finally {
			executor.shutdownNow();
		}
	}

	@Test
	@Timeout(60)
	void concurrentDifferentKeyDepositsPreserveEveryIntermediateBalance() throws Exception {
		AccountResponse account = accountService.create(new CreateAccountRequest("Parallel deposits", "1234"));
		int callers = 50;
		CountDownLatch ready = new CountDownLatch(callers);
		CountDownLatch start = new CountDownLatch(1);
		var executor = Executors.newFixedThreadPool(callers);
		try {
			List<java.util.concurrent.Future<DepositResult>> futures = new ArrayList<>();
			for (int index = 0; index < callers; index++) {
				String key = String.format("parallel-key-%02d", index);
				futures.add(executor.submit(() -> {
					ready.countDown();
					if (!start.await(10, TimeUnit.SECONDS)) {
						throw new IllegalStateException("Start gate timed out");
					}
					return depositService.deposit(account.accountNumber(), key, 1000);
				}));
			}

			assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
			start.countDown();
			List<DepositResult> results = new ArrayList<>();
			for (var future : futures) {
				results.add(future.get(40, TimeUnit.SECONDS));
			}

			assertThat(results).hasSize(callers).allMatch(result -> !result.replayed());
			assertThat(results.stream().map(result -> result.transaction().transactionId()).distinct())
				.hasSize(callers);
			assertThat(accountService.get(account.accountNumber()).balancePaise()).isEqualTo(50_000);

			List<LedgerEntry> entries =
				ledgerEntryRepository.findByAccountNumberOrderByIdAsc(account.accountNumber());
			assertThat(entries).hasSize(callers);
			Set<Long> recordedBalances = entries.stream()
				.map(LedgerEntry::getBalanceAfterPaise)
				.collect(Collectors.toSet());
			Set<Long> expectedBalances = LongStream.rangeClosed(1, callers)
				.map(index -> index * 1000L)
				.boxed()
				.collect(Collectors.toSet());
			assertThat(recordedBalances).isEqualTo(expectedBalances);
		} finally {
			executor.shutdownNow();
		}
	}
}
