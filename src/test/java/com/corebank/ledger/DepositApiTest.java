package com.corebank.ledger;

import com.corebank.test.AbstractCoreBankTest;
import com.corebank.test.MutableClock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DepositApiTest extends AbstractCoreBankTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private BankTransactionRepository transactionRepository;

	@Autowired
	private LedgerEntryRepository ledgerEntryRepository;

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
	void depositCreditsAccountWritesLedgerAndReplaysSameTransaction() throws Exception {
		long accountNumber = createAccount();
		String firstBody = """
			{"amountPaise":2500}
			""";

		var first = mockMvc.perform(post("/api/v1/accounts/{accountNumber}/deposits", accountNumber)
				.header("Idempotency-Key", "deposit-0001")
				.contentType(MediaType.APPLICATION_JSON)
				.content(firstBody))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.type").value("DEPOSIT"))
			.andExpect(jsonPath("$.accountNumber").value(accountNumber))
			.andExpect(jsonPath("$.amountPaise").value(2500))
			.andReturn().getResponse().getContentAsString();

		var replay = mockMvc.perform(post("/api/v1/accounts/{accountNumber}/deposits", accountNumber)
				.header("Idempotency-Key", "deposit-0001")
				.contentType(MediaType.APPLICATION_JSON)
				.content(firstBody))
			.andExpect(status().isOk())
			.andExpect(header().string("Idempotent-Replayed", "true"))
			.andReturn().getResponse().getContentAsString();

		assertThat(replay).isEqualTo(first);
		assertThat(transactionRepository.countByAccountNumberAndIdempotencyKey(accountNumber, "deposit-0001"))
			.isEqualTo(1);
		assertThat(ledgerEntryRepository.countByAccountNumber(accountNumber)).isEqualTo(1);
		assertThat(objectMapper.readTree(first).get("counterpartyAccount").isNull()).isTrue();
	}

	@Test
	void reusingKeyWithDifferentAmountReturns409() throws Exception {
		long accountNumber = createAccount();
		postDeposit(accountNumber, "deposit-0002", 1000)
			.andExpect(status().isCreated());

		postDeposit(accountNumber, "deposit-0002", 2000)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
	}

	@Test
	void missingAccountReturns404() throws Exception {
		postDeposit(999999999999L, "deposit-0003", 1000)
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
	}

	@Test
	void missingOrInvalidIdempotencyKeyReturns400ValidationError() throws Exception {
		mockMvc.perform(post("/api/v1/accounts/100000000001/deposits")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"amountPaise":1000}
					"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		postDeposit(100000000001L, "bad key", 1000)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	@Test
	void invalidAmountReturns400ValidationError() throws Exception {
		long accountNumber = createAccount();

		postDeposit(accountNumber, "deposit-0004", 0)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
		postDeposit(accountNumber, "deposit-0005", 100_000_001)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	@Test
	void replayBodyIsIdenticalWhenClockHasNanosecondPrecision() throws Exception {
		long accountNumber = createAccount();
		clock.setInstant(Instant.parse("2026-01-01T00:00:00.123456789Z"));

		String first = postDeposit(accountNumber, "deposit-precision-01", 4321)
			.andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString();
		String replay = postDeposit(accountNumber, "deposit-precision-01", 4321)
			.andExpect(status().isOk())
			.andExpect(header().string("Idempotent-Replayed", "true"))
			.andReturn().getResponse().getContentAsString();

		assertThat(replay).isEqualTo(first);
	}

	private org.springframework.test.web.servlet.ResultActions postDeposit(
		long accountNumber, String key, long amountPaise
	) throws Exception {
		return mockMvc.perform(post("/api/v1/accounts/{accountNumber}/deposits", accountNumber)
			.header("Idempotency-Key", key)
			.contentType(MediaType.APPLICATION_JSON)
			.content(objectMapper.writeValueAsString(new DepositRequest(amountPaise))));
	}

	private long createAccount() throws Exception {
		String response = mockMvc.perform(post("/api/v1/accounts")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"holderName":"Deposit Test","pin":"1234"}
					"""))
			.andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString();
		return objectMapper.readTree(response).get("accountNumber").asLong();
	}
}
