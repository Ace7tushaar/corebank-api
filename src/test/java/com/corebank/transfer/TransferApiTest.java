package com.corebank.transfer;

import com.corebank.account.Account;
import com.corebank.account.AccountRepository;
import com.corebank.ledger.BankTransactionRepository;
import com.corebank.ledger.DepositRequest;
import com.corebank.ledger.DepositService;
import com.corebank.ledger.LedgerEntry;
import com.corebank.ledger.LedgerEntryRepository;
import com.corebank.ledger.LedgerEntryType;
import com.corebank.test.AbstractCoreBankTest;
import com.corebank.test.MutableClock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TransferApiTest extends AbstractCoreBankTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private AccountRepository accountRepository;

	@Autowired
	private BankTransactionRepository transactionRepository;

	@Autowired
	private LedgerEntryRepository ledgerEntryRepository;

	@Autowired
	private DepositService depositService;

	@Autowired
	private MutableClock clock;

	private Instant previousClockInstant;

	@BeforeEach
	void rememberClockInstant() {
		previousClockInstant = clock.instant();
	}

	@AfterEach
	void restoreClockInstant() {
		clock.setInstant(previousClockInstant);
	}

	@Test
	void successfulTransferUpdatesBothBalancesAndWritesTwoLedgerEntries() throws Exception {
		long source = createAccount("Source");
		long destination = createAccount("Destination");
		fund(source, 10_000);

		String responseBody = transfer(source, destination, 2_500, "1234", "transfer-0001")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.type").value("TRANSFER"))
			.andExpect(jsonPath("$.accountNumber").value(source))
			.andExpect(jsonPath("$.counterpartyAccount").value(destination))
			.andExpect(jsonPath("$.amountPaise").value(2_500))
			.andReturn().getResponse().getContentAsString();
		assertThat(responseBody).doesNotContain("1234");
		JsonNode response = objectMapper.readTree(responseBody);
		UUID transactionId = UUID.fromString(response.get("transactionId").asText());

		assertThat(balance(source)).isEqualTo(7_500);
		assertThat(balance(destination)).isEqualTo(2_500);
		assertThat(ledgerEntryRepository.findByTransactionId(transactionId))
			.extracting(LedgerEntry::getEntryType)
			.containsExactlyInAnyOrder(LedgerEntryType.TRANSFER_OUT, LedgerEntryType.TRANSFER_IN);
		assertThat(ledgerEntryRepository.findByTransactionId(transactionId))
			.filteredOn(entry -> entry.getEntryType() == LedgerEntryType.TRANSFER_OUT)
			.singleElement()
			.satisfies(entry -> {
				assertThat(entry.getAccountNumber()).isEqualTo(source);
				assertThat(entry.getBalanceAfterPaise()).isEqualTo(7_500);
				assertThat(entry.getCounterpartyAccount()).isEqualTo(destination);
			});
		assertThat(ledgerEntryRepository.findByTransactionId(transactionId))
			.filteredOn(entry -> entry.getEntryType() == LedgerEntryType.TRANSFER_IN)
			.singleElement()
			.satisfies(entry -> {
				assertThat(entry.getAccountNumber()).isEqualTo(destination);
				assertThat(entry.getBalanceAfterPaise()).isEqualTo(2_500);
				assertThat(entry.getCounterpartyAccount()).isEqualTo(source);
			});
	}

	@Test
	void replayReturnsIdenticalBodyAndDoesNotDebitAgain() throws Exception {
		long source = createAccount("Replay source");
		long destination = createAccount("Replay destination");
		fund(source, 9_000);

		String first = transfer(source, destination, 2_000, "1234", "transfer-replay-1")
			.andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString();
		String replay = transfer(source, destination, 2_000, "1234", "transfer-replay-1")
			.andExpect(status().isOk())
			.andExpect(header().string("Idempotent-Replayed", "true"))
			.andReturn().getResponse().getContentAsString();

		assertThat(replay).isEqualTo(first);
		assertThat(balance(source)).isEqualTo(7_000);
		assertThat(balance(destination)).isEqualTo(2_000);
		assertThat(transactionRepository.countByAccountNumberAndIdempotencyKey(source, "transfer-replay-1"))
			.isEqualTo(1);
	}

	@Test
	void replayAtZeroBalanceChecksIdempotencyBeforeBalance() throws Exception {
		long source = createAccount("Zero-balance replay source");
		long destination = createAccount("Zero-balance replay destination");
		fund(source, 1_000);

		String first = transfer(source, destination, 1_000, "1234", "transfer-zero-01")
			.andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString();
		String replay = transfer(source, destination, 1_000, "1234", "transfer-zero-01")
			.andExpect(status().isOk())
			.andExpect(header().string("Idempotent-Replayed", "true"))
			.andReturn().getResponse().getContentAsString();

		assertThat(replay).isEqualTo(first);
		assertThat(balance(source)).isZero();
	}

	@Test
	void reusingTransferKeyWithDifferentAmountOrDestinationReturns409() throws Exception {
		long source = createAccount("Key source");
		long destination = createAccount("Key destination");
		long otherDestination = createAccount("Other destination");
		fund(source, 10_000);

		transfer(source, destination, 1_000, "1234", "transfer-key-01")
			.andExpect(status().isCreated());
		transfer(source, destination, 2_000, "1234", "transfer-key-01")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
		transfer(source, otherDestination, 1_000, "1234", "transfer-key-01")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
		assertThat(balance(source)).isEqualTo(9_000);
	}

	@Test
	void insufficientFundsDoesNotStoreTransactionAndSameKeyCanBeRetriedAfterDeposit() throws Exception {
		long source = createAccount("Insufficient source");
		long destination = createAccount("Insufficient destination");
		fund(source, 500);

		transfer(source, destination, 1_000, "1234", "transfer-funds-01")
			.andExpect(status().isUnprocessableEntity())
			.andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"));
		assertThat(transactionRepository.findByAccountNumberAndIdempotencyKey(source, "transfer-funds-01"))
			.isEmpty();

		fund(source, 1_000);
		transfer(source, destination, 1_000, "1234", "transfer-funds-01")
			.andExpect(status().isCreated());
		assertThat(balance(source)).isEqualTo(500);
		assertThat(balance(destination)).isEqualTo(1_000);
	}

	@Test
	void sameAccountAndMissingAccountsReturnExpectedErrors() throws Exception {
		long existing = createAccount("Same account");

		transfer(existing, existing, 100, "1234", "transfer-same-01")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("SAME_ACCOUNT"));
		transfer(999_999_999_991L, existing, 100, "1234", "transfer-missing-1")
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
		transfer(existing, 999_999_999_992L, 100, "1234", "transfer-missing-2")
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
	}

	@Test
	void wrongPinReturnsRemainingAttemptsAndPersistsCounter() throws Exception {
		long source = createAccount("Wrong PIN source");
		long destination = createAccount("Wrong PIN destination");
		fund(source, 2_000);

		String body = transfer(source, destination, 500, "9999", "transfer-wrong-01")
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("INVALID_PIN"))
			.andExpect(jsonPath("$.remainingAttempts").value(4))
			.andReturn().getResponse().getContentAsString();

		assertThat(body).doesNotContain("9999").doesNotContain("1234");
		assertThat(account(source).getFailedPinAttempts()).isEqualTo(1);
		assertThat(balance(source)).isEqualTo(2_000);
		assertThat(transactionRepository.findByAccountNumberAndIdempotencyKey(source, "transfer-wrong-01"))
			.isEmpty();
	}

	@Test
	void pinLocksAfterFiveFailuresThenExpiresAndCorrectTransferResetsCounter() throws Exception {
		long source = createAccount("Lock source");
		long destination = createAccount("Lock destination");
		fund(source, 5_000);

		for (int attempt = 1; attempt <= 4; attempt++) {
			transfer(source, destination, 100, "9999", "transfer-lock-" + attempt)
				.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.remainingAttempts").value(5 - attempt));
		}
		String lockedBody = transfer(source, destination, 100, "9999", "transfer-lock-5")
			.andExpect(status().isLocked())
			.andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"))
			.andReturn().getResponse().getContentAsString();
		assertThat(lockedBody).doesNotContain("9999").doesNotContain("1234");
		assertThat(account(source).getFailedPinAttempts()).isEqualTo(5);

		String correctPinWhileLocked = transfer(source, destination, 100, "1234", "transfer-lock-6")
			.andExpect(status().isLocked())
			.andReturn().getResponse().getContentAsString();
		assertThat(correctPinWhileLocked).doesNotContain("1234");

		Instant lockedUntil = account(source).getLockedUntil();
		clock.setInstant(lockedUntil.plusNanos(1));
		transfer(source, destination, 100, "1234", "transfer-after-expiry")
			.andExpect(status().isCreated());

		Account unlocked = account(source);
		assertThat(unlocked.getFailedPinAttempts()).isZero();
		assertThat(unlocked.getLockedUntil()).isNull();
		assertThat(balance(source)).isEqualTo(4_900);
	}

	@Test
	void lockedUntilIsMicrosecondPrecisionAndSameInFifthAndSixthResponses() throws Exception {
		long source = createAccount("Precise lock source");
		long destination = createAccount("Precise lock destination");
		clock.setInstant(Instant.parse("2026-01-01T00:00:00.123456789Z"));

		for (int attempt = 1; attempt <= 4; attempt++) {
			transfer(source, destination, 100, "9999", "transfer-precise-" + attempt)
				.andExpect(status().isUnauthorized());
		}
		String fifthResponse = transfer(source, destination, 100, "9999", "transfer-precise-5")
			.andExpect(status().isLocked())
			.andReturn().getResponse().getContentAsString();
		String sixthResponse = transfer(source, destination, 100, "1234", "transfer-precise-6")
			.andExpect(status().isLocked())
			.andReturn().getResponse().getContentAsString();

		String fifthLockedUntil = objectMapper.readTree(fifthResponse).get("lockedUntil").asText();
		String sixthLockedUntil = objectMapper.readTree(sixthResponse).get("lockedUntil").asText();
		assertThat(sixthLockedUntil).isEqualTo(fifthLockedUntil);
		assertThat(fifthLockedUntil).isEqualTo(account(source).getLockedUntil().toString());
	}

	@Test
	void wrongPinAfterExpiredLockRestartsCounterAtOne() throws Exception {
		long source = createAccount("Expired lock source");
		long destination = createAccount("Expired lock destination");

		for (int attempt = 1; attempt <= 5; attempt++) {
			transfer(source, destination, 100, "9999", "transfer-expired-" + attempt)
				.andExpect(attempt == 5 ? status().isLocked() : status().isUnauthorized());
		}
		Instant lockedUntil = account(source).getLockedUntil();
		clock.setInstant(lockedUntil.plusSeconds(1));

		transfer(source, destination, 100, "9999", "transfer-expired-wrong")
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("INVALID_PIN"))
			.andExpect(jsonPath("$.remainingAttempts").value(4));
		assertThat(account(source).getFailedPinAttempts()).isEqualTo(1);
		assertThat(account(source).getLockedUntil()).isNull();
	}

	@Test
	void successfulTransferClearsSubThresholdPinFailures() throws Exception {
		long source = createAccount("Reset source");
		long destination = createAccount("Reset destination");
		fund(source, 1_000);
		transfer(source, destination, 100, "9999", "transfer-reset-bad")
			.andExpect(status().isUnauthorized());
		assertThat(account(source).getFailedPinAttempts()).isEqualTo(1);

		transfer(source, destination, 100, "1234", "transfer-reset-good")
			.andExpect(status().isCreated());
		assertThat(account(source).getFailedPinAttempts()).isZero();
	}

	@Test
	void transferToLockedDestinationIsAllowed() throws Exception {
		long source = createAccount("Transfer source");
		long destination = createAccount("Locked destination");
		fund(source, 2_000);
		fund(destination, 500);

		for (int attempt = 1; attempt <= 5; attempt++) {
			transfer(destination, source, 100, "9999", "destination-lock-" + attempt)
				.andExpect(attempt == 5 ? status().isLocked() : status().isUnauthorized());
		}
		assertThat(account(destination).getLockedUntil()).isNotNull();

		transfer(source, destination, 700, "1234", "transfer-to-locked")
			.andExpect(status().isCreated());
		assertThat(balance(source)).isEqualTo(1_300);
		assertThat(balance(destination)).isEqualTo(1_200);
	}

	@Test
	void transferValidationRequiresValidPinAndAmountAndNeverReturnsPin() throws Exception {
		long source = createAccount("Validation source");
		long destination = createAccount("Validation destination");
		String missingPin = mockMvc.perform(post("/api/v1/transfers")
				.header("Idempotency-Key", "transfer-val-01")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"fromAccount":%d,"toAccount":%d,"amountPaise":10}
					""".formatted(source, destination)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
			.andReturn().getResponse().getContentAsString();
		assertThat(missingPin).doesNotContain("1234");

		transfer(source, destination, 0, "1234", "transfer-val-02")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
		transfer(source, destination, 20_000_001, "1234", "transfer-val-03")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
		transfer(source, destination, 1, "123", "transfer-val-04")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
		transfer(source, destination, 1, "1234567", "transfer-val-05")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	@Test
	void missingAccountNumbersReturn400ValidationErrorBeforeTransferLogic() throws Exception {
		mockMvc.perform(post("/api/v1/transfers")
				.header("Idempotency-Key", "transfer-missing-from")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of(
					"toAccount", 100_000_000_001L, "amountPaise", 10, "pin", "1234"))))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		mockMvc.perform(post("/api/v1/transfers")
				.header("Idempotency-Key", "transfer-missing-to")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of(
					"fromAccount", 100_000_000_001L, "amountPaise", 10, "pin", "1234"))))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		mockMvc.perform(post("/api/v1/transfers")
				.header("Idempotency-Key", "transfer-missing-both")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("amountPaise", 10, "pin", "1234"))))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
			.andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not("SAME_ACCOUNT")));
	}

	@Test
	void missingIdempotencyKeyReturns400ValidationError() throws Exception {
		mockMvc.perform(post("/api/v1/transfers")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(new TransferRequest(1, 2, 10, "1234"))))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	@Test
	void transferRequestToStringMasksPin() {
		assertThat(new TransferRequest(1, 2, 100, "1234").toString())
			.doesNotContain("1234")
			.contains("****");
	}

	private ResultActions transfer(
		long fromAccount,
		long toAccount,
		long amountPaise,
		String pin,
		String idempotencyKey
	) throws Exception {
		return mockMvc.perform(post("/api/v1/transfers")
			.header("Idempotency-Key", idempotencyKey)
			.contentType(MediaType.APPLICATION_JSON)
			.content(objectMapper.writeValueAsString(
				new TransferRequest(fromAccount, toAccount, amountPaise, pin))));
	}

	private long createAccount(String holderName) throws Exception {
		String response = mockMvc.perform(post("/api/v1/accounts")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("holderName", holderName, "pin", "1234"))))
			.andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString();
		return objectMapper.readTree(response).get("accountNumber").asLong();
	}

	private void fund(long accountNumber, long amountPaise) {
		depositService.deposit(accountNumber, "funding-key-" + UUID.randomUUID(), amountPaise);
	}

	private Account account(long accountNumber) {
		return accountRepository.findById(accountNumber).orElseThrow();
	}

	private long balance(long accountNumber) {
		return account(accountNumber).getBalancePaise();
	}
}
