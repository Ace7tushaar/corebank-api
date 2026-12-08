package com.corebank.statement;

import com.corebank.ledger.DepositRequest;
import com.corebank.test.AbstractCoreBankTest;
import com.corebank.transfer.TransferRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class StatementApiTest extends AbstractCoreBankTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

	@Test
	void fortyFiveEntriesArePagedByDescendingIdInTwentyTwentyFivePages() throws Exception {
		long accountNumber = createAccount("Page sequence");
		createDeposits(accountNumber, 45, "statement-page");

		JsonNode first = readStatement(accountNumber, 20, null);
		JsonNode second = readStatement(accountNumber, 20, first.get("nextCursor").asLong());
		JsonNode third = readStatement(accountNumber, 20, second.get("nextCursor").asLong());

		assertThat(first.get("items").size()).isEqualTo(20);
		assertThat(second.get("items").size()).isEqualTo(20);
		assertThat(third.get("items").size()).isEqualTo(5);
		assertThat(first.get("hasMore").booleanValue()).isTrue();
		assertThat(second.get("hasMore").booleanValue()).isTrue();
		assertThat(third.get("hasMore").booleanValue()).isFalse();
		assertThat(third.get("nextCursor").isNull()).isTrue();

		List<Long> ids = new ArrayList<>();
		appendIds(ids, first);
		appendIds(ids, second);
		appendIds(ids, third);
		assertThat(ids).hasSize(45);
		assertThat(new HashSet<>(ids)).hasSize(45);
		assertStrictlyDescending(ids);
	}

	@Test
	void keysetPagesRemainStableWhenANewDepositIsInsertedBetweenPages() throws Exception {
		long accountNumber = createAccount("Stable pages");
		createDeposits(accountNumber, 45, "statement-stable");
		JsonNode originalSnapshot = readStatement(accountNumber, 100, null);
		List<Long> originalIds = ids(originalSnapshot);

		JsonNode first = readStatement(accountNumber, 20, null);
		deposit(accountNumber, "statement-new-insert", 1);

		JsonNode second = readStatement(accountNumber, 20, first.get("nextCursor").asLong());
		JsonNode third = readStatement(accountNumber, 20, second.get("nextCursor").asLong());

		List<Long> continuationIds = new ArrayList<>();
		appendIds(continuationIds, second);
		appendIds(continuationIds, third);
		assertThat(continuationIds).containsExactlyElementsOf(originalIds.subList(20, originalIds.size()));
		assertThat(new HashSet<>(continuationIds)).hasSize(25);
		assertThat(continuationIds).doesNotContain(ids(first).toArray(Long[]::new));
		JsonNode freshFirstPage = readStatement(accountNumber, 20, null);
		assertThat(ids(freshFirstPage).getFirst()).isGreaterThan(originalIds.getFirst());
		assertThat(freshFirstPage.get("items").get(0).get("balanceAfterPaise").asLong()).isEqualTo(46);
	}

	@Test
	void statementsShowCorrectTransferEntriesForSenderAndReceiver() throws Exception {
		long sender = createAccount("Statement sender");
		long receiver = createAccount("Statement receiver");
		deposit(sender, "statement-transfer-fund", 5_000);
		String transferBody = mockMvc.perform(post("/api/v1/transfers")
				.header("Idempotency-Key", "statement-transfer")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(
					new TransferRequest(sender, receiver, 1_200, "1234"))))
			.andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString();
		String transactionId = objectMapper.readTree(transferBody).get("transactionId").asText();

		JsonNode senderItems = readStatement(sender, 20, null);
		JsonNode receiverItems = readStatement(receiver, 20, null);
		JsonNode transferOut = findEntry(senderItems, "TRANSFER_OUT");
		JsonNode transferIn = findEntry(receiverItems, "TRANSFER_IN");

		assertThat(transferOut.get("counterpartyAccount").asLong()).isEqualTo(receiver);
		assertThat(transferOut.get("balanceAfterPaise").asLong()).isEqualTo(3_800);
		assertThat(transferIn.get("counterpartyAccount").asLong()).isEqualTo(sender);
		assertThat(transferIn.get("balanceAfterPaise").asLong()).isEqualTo(1_200);
		assertThat(transferOut.get("transactionId").asText()).isEqualTo(transactionId);
		assertThat(transferIn.get("transactionId").asText()).isEqualTo(transactionId);
	}

	@Test
	void accountStatementNeverContainsAnotherAccountsEntries() throws Exception {
		long firstAccount = createAccount("First owner");
		long secondAccount = createAccount("Second owner");
		createDeposits(firstAccount, 3, "statement-owner-one");
		createDeposits(secondAccount, 2, "statement-owner-two");

		List<Long> firstIds = ids(readStatement(firstAccount, 20, null));
		List<Long> secondIds = ids(readStatement(secondAccount, 20, null));

		assertThat(firstIds).hasSize(3);
		assertThat(secondIds).hasSize(2);
		assertThat(firstIds).doesNotContainAnyElementsOf(secondIds);
	}

	@Test
	void validatesParametersUnknownAccountAndEmptyStatement() throws Exception {
		long accountNumber = createAccount("Empty statement");

		assertValidationError(statement(accountNumber, 0, null));
		assertValidationError(statement(accountNumber, 101, null));
		mockMvc.perform(get("/api/v1/accounts/{accountNumber}/statement", accountNumber)
				.param("limit", "not-a-number"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
		assertValidationError(statement(accountNumber, 20, 0L));
		assertValidationError(statement(accountNumber, 20, -1L));
		mockMvc.perform(get("/api/v1/accounts/{accountNumber}/statement", accountNumber)
				.param("cursor", "not-a-number"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		mockMvc.perform(get("/api/v1/accounts/999999999999/statement"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));

		JsonNode empty = readStatement(accountNumber, null, null);
		assertThat(empty.get("items").isArray()).isTrue();
		assertThat(empty.get("items").size()).isZero();
		assertThat(empty.get("hasMore").booleanValue()).isFalse();
		assertThat(empty.get("nextCursor").isNull()).isTrue();
	}

	@Test
	void exactlyTwentyEntriesFitOneFullPageWithoutMore() throws Exception {
		long accountNumber = createAccount("Exactly twenty");
		createDeposits(accountNumber, 20, "statement-exact-20");

		JsonNode page = readStatement(accountNumber, 20, null);

		assertThat(page.get("items").size()).isEqualTo(20);
		assertThat(page.get("hasMore").booleanValue()).isFalse();
		assertThat(page.get("nextCursor").isNull()).isTrue();
	}

	@Test
	void twentyFirstEntryProducesOneItemFinalPage() throws Exception {
		long accountNumber = createAccount("Exactly twenty-one");
		createDeposits(accountNumber, 21, "statement-exact-21");

		JsonNode first = readStatement(accountNumber, 20, null);
		JsonNode second = readStatement(accountNumber, 20, first.get("nextCursor").asLong());

		List<Long> entryIds = new ArrayList<>();
		appendIds(entryIds, first);
		appendIds(entryIds, second);
		assertThat(first.get("items").size()).isEqualTo(20);
		assertThat(first.get("hasMore").booleanValue()).isTrue();
		assertThat(first.get("nextCursor").isNull()).isFalse();
		assertThat(second.get("items").size()).isEqualTo(1);
		assertThat(second.get("hasMore").booleanValue()).isFalse();
		assertThat(second.get("nextCursor").isNull()).isTrue();
		assertThat(new HashSet<>(entryIds)).hasSize(21);
		assertStrictlyDescending(entryIds);
	}

	@Test
	void cursorEqualToOldestEntryReturnsAnEmptyFinalPage() throws Exception {
		long accountNumber = createAccount("Oldest cursor");
		createDeposits(accountNumber, 3, "statement-oldest");
		JsonNode allEntries = readStatement(accountNumber, 100, null);
		long oldestEntryId = ids(allEntries).getLast();

		JsonNode page = readStatement(accountNumber, 20, oldestEntryId);

		assertThat(page.get("items").size()).isZero();
		assertThat(page.get("hasMore").booleanValue()).isFalse();
		assertThat(page.get("nextCursor").isNull()).isTrue();
	}

	@Test
	void limitOneAndMaximumLimitAreAccepted() throws Exception {
		long accountNumber = createAccount("Limit boundaries");
		createDeposits(accountNumber, 2, "statement-limit-bound");

		JsonNode oneItemPage = readStatement(accountNumber, 1, null);
		assertThat(oneItemPage.get("items").size()).isEqualTo(1);
		assertThat(oneItemPage.get("hasMore").booleanValue()).isTrue();
		assertThat(oneItemPage.get("nextCursor").isNull()).isFalse();

		mockMvc.perform(get("/api/v1/accounts/{accountNumber}/statement", accountNumber)
				.param("limit", "100"))
			.andExpect(status().isOk());
	}

	private ResultActions statement(long accountNumber, Integer limit, Long cursor) throws Exception {
		var request = get("/api/v1/accounts/{accountNumber}/statement", accountNumber);
		if (limit != null) {
			request.param("limit", limit.toString());
		}
		if (cursor != null) {
			request.param("cursor", cursor.toString());
		}
		return mockMvc.perform(request);
	}

	private JsonNode readStatement(long accountNumber, Integer limit, Long cursor) throws Exception {
		return objectMapper.readTree(statement(accountNumber, limit, cursor)
			.andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString());
	}

	private long createAccount(String holderName) throws Exception {
		String response = mockMvc.perform(post("/api/v1/accounts")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("holderName", holderName, "pin", "1234"))))
			.andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString();
		return objectMapper.readTree(response).get("accountNumber").asLong();
	}

	private void createDeposits(long accountNumber, int count, String keyPrefix) throws Exception {
		for (int index = 0; index < count; index++) {
			deposit(accountNumber, keyPrefix + String.format("-%02d", index), 1);
		}
	}

	private void deposit(long accountNumber, String key, long amountPaise) throws Exception {
		mockMvc.perform(post("/api/v1/accounts/{accountNumber}/deposits", accountNumber)
				.header("Idempotency-Key", key)
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(new DepositRequest(amountPaise))))
			.andExpect(status().isCreated());
	}

	private JsonNode findEntry(JsonNode response, String entryType) {
		for (JsonNode item : response.get("items")) {
			if (item.get("entryType").asText().equals(entryType)) {
				return item;
			}
		}
		throw new AssertionError("Missing ledger entry type " + entryType);
	}

	private List<Long> ids(JsonNode response) {
		List<Long> entryIds = new ArrayList<>();
		appendIds(entryIds, response);
		return entryIds;
	}

	private void appendIds(List<Long> ids, JsonNode response) {
		for (JsonNode item : response.get("items")) {
			ids.add(item.get("entryId").asLong());
		}
	}

	private void assertStrictlyDescending(List<Long> ids) {
		for (int index = 1; index < ids.size(); index++) {
			assertThat(ids.get(index - 1)).isGreaterThan(ids.get(index));
		}
	}

	private void assertValidationError(ResultActions result) throws Exception {
		result.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}
}
