package com.corebank.concurrency;

import com.corebank.account.AccountResponse;
import com.corebank.account.AccountService;
import com.corebank.account.AccountLockedException;
import com.corebank.account.CreateAccountRequest;
import com.corebank.account.InvalidPinException;
import com.corebank.ledger.BankTransactionRepository;
import com.corebank.ledger.DepositService;
import com.corebank.ledger.LedgerEntryRepository;
import com.corebank.ledger.LedgerEntryType;
import com.corebank.test.AbstractCoreBankTest;
import com.corebank.transfer.InsufficientFundsException;
import com.corebank.transfer.TransferRequest;
import com.corebank.transfer.TransferResult;
import com.corebank.transfer.TransferService;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.RepetitionInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;

class TransferConcurrencyTest extends AbstractCoreBankTest {

	private static final int THREAD_COUNT = 32;
	private static final long ACCOUNT_FUNDING_PAISE = 1_000_000;

	@Autowired
	private AccountService accountService;

	@Autowired
	private DepositService depositService;

	@Autowired
	private TransferService transferService;

	@Autowired
	private BankTransactionRepository transactionRepository;

	@Autowired
	private LedgerEntryRepository ledgerEntryRepository;

	@Autowired
	private JdbcClient jdbcClient;

	@RepeatedTest(5)
	@Timeout(60)
	void oppositeDirectionTransfersPreserveMoneyAndLedgerInvariants(RepetitionInfo repetitionInfo)
		throws Exception {
		long seed = 51_000L + repetitionInfo.getCurrentRepetition();
		System.out.println("T1 seed=" + seed);
		Random random = new Random(seed);

		AccountResponse accountA = createAccount("T1 account A");
		AccountResponse accountB = createAccount("T1 account B");
		fund(accountA.accountNumber(), "t1-fund-a-" + repetitionInfo.getCurrentRepetition());
		fund(accountB.accountNumber(), "t1-fund-b-" + repetitionInfo.getCurrentRepetition());
		List<Long> accountNumbers = List.of(accountA.accountNumber(), accountB.accountNumber());
		List<Callable<TransferResult>> tasks = new ArrayList<>();

		for (int index = 0; index < 100; index++) {
			tasks.add(transferTask(accountA.accountNumber(), accountB.accountNumber(),
				random.nextInt(500) + 1, "t1-" + repetitionInfo.getCurrentRepetition() + "-ab-" + index));
			tasks.add(transferTask(accountB.accountNumber(), accountA.accountNumber(),
				random.nextInt(500) + 1, "t1-" + repetitionInfo.getCurrentRepetition() + "-ba-" + index));
		}

		List<TaskOutcome<TransferResult>> outcomes = runTogether(tasks);
		assertAllTransfersSucceeded(outcomes, 200);
		invariants().assertConsistent(accountNumbers, 2 * ACCOUNT_FUNDING_PAISE, 200);
	}

	@RepeatedTest(5)
	@Timeout(60)
	void manyAccountsAndThreeAccountRingPreserveMoneyAndLedgerInvariants(RepetitionInfo repetitionInfo)
		throws Exception {
		long seed = 52_000L + repetitionInfo.getCurrentRepetition();
		System.out.println("T2 seed=" + seed);
		Random random = new Random(seed);

		List<AccountResponse> accounts = new ArrayList<>();
		List<Long> accountNumbers = new ArrayList<>();
		for (int index = 0; index < 10; index++) {
			AccountResponse account = createAccount("T2 account " + index);
			accounts.add(account);
			accountNumbers.add(account.accountNumber());
			fund(account.accountNumber(),
				"t2-fund-" + repetitionInfo.getCurrentRepetition() + "-" + index);
		}

		List<Callable<TransferResult>> tasks = new ArrayList<>();
		int keyIndex = 0;
		for (int index = 0; index < 500; index++) {
			int fromIndex = random.nextInt(accounts.size());
			int toIndex = random.nextInt(accounts.size() - 1);
			if (toIndex >= fromIndex) {
				toIndex++;
			}
			tasks.add(transferTask(
				accounts.get(fromIndex).accountNumber(),
				accounts.get(toIndex).accountNumber(),
				random.nextInt(500) + 1,
				"t2-" + repetitionInfo.getCurrentRepetition() + "-" + keyIndex++
			));
		}

		for (int index = 0; index < 100; index++) {
			tasks.add(transferTask(
				accounts.get(0).accountNumber(), accounts.get(1).accountNumber(),
				random.nextInt(500) + 1, "t2-" + repetitionInfo.getCurrentRepetition() + "-" + keyIndex++));
			tasks.add(transferTask(
				accounts.get(1).accountNumber(), accounts.get(2).accountNumber(),
				random.nextInt(500) + 1, "t2-" + repetitionInfo.getCurrentRepetition() + "-" + keyIndex++));
			tasks.add(transferTask(
				accounts.get(2).accountNumber(), accounts.get(0).accountNumber(),
				random.nextInt(500) + 1, "t2-" + repetitionInfo.getCurrentRepetition() + "-" + keyIndex++));
		}

		List<TaskOutcome<TransferResult>> outcomes = runTogether(tasks);
		assertAllTransfersSucceeded(outcomes, 800);
		invariants().assertConsistent(accountNumbers, 10 * ACCOUNT_FUNDING_PAISE, 800);
	}

	@Test
	@Timeout(60)
	void sameKeyIdempotencyRaceCreatesOneTransferAndOneDebit() throws Exception {
		AccountResponse source = createAccount("T3 source");
		AccountResponse destination = createAccount("T3 destination");
		fund(source.accountNumber(), "t3-fund-source");
		String idempotencyKey = "t3-shared-key";
		List<Callable<TransferResult>> tasks = new ArrayList<>();
		for (int index = 0; index < 20; index++) {
			tasks.add(transferTask(
				source.accountNumber(), destination.accountNumber(), 20_000, idempotencyKey));
		}

		List<TaskOutcome<TransferResult>> outcomes = runTogether(tasks);
		assertThat(outcomes).hasSize(20).allSatisfy(outcome -> {
			assertThat(outcome.failure()).isNull();
			assertThat(outcome.result()).isNotNull();
		});
		List<TransferResult> results = outcomes.stream().map(TaskOutcome::result).toList();
		UUID transactionId = results.getFirst().transaction().transactionId();
		assertThat(results).allSatisfy(result ->
			assertThat(result.transaction().transactionId()).isEqualTo(transactionId));
		assertThat(results.stream().filter(result -> !result.replayed())).hasSize(1);
		assertThat(results.stream().filter(TransferResult::replayed)).hasSize(19);
		assertThat(transactionRepository.countByAccountNumberAndIdempotencyKey(
			source.accountNumber(), idempotencyKey)).isEqualTo(1);
		assertThat(ledgerEntryRepository.findByTransactionId(transactionId))
			.extracting(entry -> entry.getEntryType())
			.containsExactlyInAnyOrder(LedgerEntryType.TRANSFER_OUT, LedgerEntryType.TRANSFER_IN);
		assertThat(accountService.get(source.accountNumber()).balancePaise())
			.isEqualTo(ACCOUNT_FUNDING_PAISE - 20_000);
		invariants().assertConsistent(
			List.of(source.accountNumber(), destination.accountNumber()), ACCOUNT_FUNDING_PAISE, 1);
	}

	@Test
	@Timeout(60)
	void overdraftRaceAllowsExactlyTenTransfersAndRejectsTheRest() throws Exception {
		AccountResponse source = createAccount("T4 source");
		AccountResponse destination = createAccount("T4 destination");
		depositService.deposit(source.accountNumber(), "t4-fund-source", 10_000);
		List<Callable<TransferResult>> tasks = new ArrayList<>();
		for (int index = 0; index < 50; index++) {
			tasks.add(transferTask(source.accountNumber(), destination.accountNumber(),
				1_000, "t4-transfer-" + index));
		}

		List<TaskOutcome<TransferResult>> outcomes = runTogether(tasks);
		List<TaskOutcome<TransferResult>> succeeded = outcomes.stream()
			.filter(outcome -> outcome.failure() == null)
			.toList();
		List<TaskOutcome<TransferResult>> failed = outcomes.stream()
			.filter(outcome -> outcome.failure() != null)
			.toList();
		assertThat(outcomes).hasSize(50);
		assertThat(succeeded).hasSize(10);
		assertThat(failed).hasSize(40).allSatisfy(outcome ->
			assertThat(outcome.failure()).isInstanceOf(InsufficientFundsException.class));
		assertThat(accountService.get(source.accountNumber()).balancePaise()).isZero();
		invariants().assertConsistent(
			List.of(source.accountNumber(), destination.accountNumber()), 10_000, 10);
	}

	@Test
	@Timeout(60)
	void pinFailureRacePersistsExactlyFiveFailedAttempts() throws Exception {
		AccountResponse source = createAccount("T5 source");
		AccountResponse destination = createAccount("T5 destination");
		fund(source.accountNumber(), "t5-fund-source");
		fund(destination.accountNumber(), "t5-fund-destination");
		List<Callable<TransferResult>> tasks = new ArrayList<>();
		for (int index = 0; index < 10; index++) {
			tasks.add(() -> transferService.transfer(
				new TransferRequest(source.accountNumber(), destination.accountNumber(), 100, "9999"),
				"t5-wrong-pin-" + UUID.randomUUID()));
		}

		List<TaskOutcome<TransferResult>> outcomes = runTogether(tasks);
		assertThat(outcomes).hasSize(10);
		assertThat(outcomes.stream()
			.filter(outcome -> outcome.failure() instanceof InvalidPinException))
			.hasSize(4);
		assertThat(outcomes.stream()
			.filter(outcome -> outcome.failure() instanceof AccountLockedException))
			.hasSize(6);
		assertThat(outcomes).allSatisfy(outcome -> {
			assertThat(outcome.result()).isNull();
			assertThat(outcome.failure()).isInstanceOfAny(InvalidPinException.class, AccountLockedException.class);
		});
		long failedAttempts = jdbcClient.sql("""
				SELECT failed_pin_attempts
				FROM accounts
				WHERE account_number = :accountNumber
				""")
			.param("accountNumber", source.accountNumber())
			.query(Long.class)
			.single();
		assertThat(failedAttempts).isEqualTo(5);
		assertThat(accountService.get(source.accountNumber()).balancePaise())
			.isEqualTo(ACCOUNT_FUNDING_PAISE);
		invariants().assertConsistent(
			List.of(source.accountNumber(), destination.accountNumber()), 2 * ACCOUNT_FUNDING_PAISE, 0);
	}

	private AccountResponse createAccount(String holderName) {
		return accountService.create(new CreateAccountRequest(holderName, "1234"));
	}

	private void fund(long accountNumber, String key) {
		depositService.deposit(accountNumber, key, ACCOUNT_FUNDING_PAISE);
	}

	private Callable<TransferResult> transferTask(
		long fromAccount,
		long toAccount,
		long amountPaise,
		String idempotencyKey
	) {
		return () -> transferService.transfer(
			new TransferRequest(fromAccount, toAccount, amountPaise, "1234"),
			idempotencyKey
		);
	}

	private LedgerInvariants invariants() {
		return new LedgerInvariants(jdbcClient);
	}

	private void assertAllTransfersSucceeded(List<TaskOutcome<TransferResult>> outcomes, int expectedCount) {
		assertThat(outcomes).hasSize(expectedCount).allSatisfy(outcome -> {
			assertThat(outcome.failure()).isNull();
			assertThat(outcome.result()).isNotNull();
			assertThat(outcome.result().replayed()).isFalse();
		});
	}

	private <T> List<TaskOutcome<T>> runTogether(List<Callable<T>> tasks) throws Exception {
		ExecutorService executor = Executors.newFixedThreadPool(THREAD_COUNT);
		CountDownLatch ready = new CountDownLatch(Math.min(tasks.size(), THREAD_COUNT));
		CountDownLatch start = new CountDownLatch(1);
		List<Future<TaskOutcome<T>>> futures = new ArrayList<>(tasks.size());
		try {
			for (Callable<T> task : tasks) {
				futures.add(executor.submit(() -> {
					ready.countDown();
					try {
						if (!start.await(15, TimeUnit.SECONDS)) {
							throw new TimeoutException("Concurrent test start gate timed out");
						}
						return TaskOutcome.succeeded(task.call());
					} catch (Exception exception) {
						return TaskOutcome.failed(exception);
					}
				}));
			}

			boolean allWorkersReady = ready.await(15, TimeUnit.SECONDS);
			start.countDown();
			assertThat(allWorkersReady).isTrue();

			List<TaskOutcome<T>> outcomes = new ArrayList<>(tasks.size());
			for (Future<TaskOutcome<T>> future : futures) {
				try {
					outcomes.add(future.get(45, TimeUnit.SECONDS));
				} catch (ExecutionException exception) {
					outcomes.add(TaskOutcome.failed(exception.getCause()));
				}
			}
			return outcomes;
		} finally {
			start.countDown();
			executor.shutdownNow();
			executor.awaitTermination(5, TimeUnit.SECONDS);
		}
	}

	private record TaskOutcome<T>(T result, Throwable failure) {
		private static <T> TaskOutcome<T> succeeded(T result) {
			return new TaskOutcome<>(result, null);
		}

		private static <T> TaskOutcome<T> failed(Throwable failure) {
			return new TaskOutcome<>(null, failure);
		}
	}
}
