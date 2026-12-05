package com.corebank.account;

import com.corebank.test.AbstractCoreBankTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AccountApiTest extends AbstractCoreBankTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private AccountRepository accountRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private ObjectMapper objectMapper;

	@Test
	void createAndGetAccount() throws Exception {
		String response = mockMvc.perform(post("/api/v1/accounts")
				.contentType("application/json")
				.content("""
					{"holderName":"Alice","pin":"1234"}
					"""))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.holderName").value("Alice"))
			.andExpect(jsonPath("$.balancePaise").value(0))
			.andExpect(jsonPath("$.accountNumber").isNumber())
			.andReturn().getResponse().getContentAsString();

		assertThat(response).doesNotContain("1234").doesNotContain("pinHash");
		String accountNumber = objectMapper.readTree(response).get("accountNumber").asText();

		mockMvc.perform(get("/api/v1/accounts/" + accountNumber))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.holderName").value("Alice"))
			.andExpect(jsonPath("$.balancePaise").value(0));

		Account account = accountRepository.findById(Long.parseLong(accountNumber)).orElseThrow();
		assertThat(passwordEncoder.matches("1234", account.getPinHash())).isTrue();
		assertThat(account.getPinHash()).doesNotContain("1234");
	}

	@Test
	void missingAccountReturns404() throws Exception {
		mockMvc.perform(get("/api/v1/accounts/999999999999"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
	}

	@Test
	void invalidHolderAndPinReturn400() throws Exception {
		String response = mockMvc.perform(post("/api/v1/accounts")
				.contentType("application/json")
				.content("""
					{"holderName":"","pin":"12ab"}
					"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
			.andReturn().getResponse().getContentAsString();
		assertThat(response).doesNotContain("12ab");
	}

	@Test
	void missingPinReturns400ValidationError() throws Exception {
		mockMvc.perform(post("/api/v1/accounts")
				.contentType("application/json")
				.content("""
					{"holderName":"Alice"}
					"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	@Test
	void missingHolderNameReturns400ValidationError() throws Exception {
		mockMvc.perform(post("/api/v1/accounts")
				.contentType("application/json")
				.content("""
					{"pin":"1234"}
					"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	@Test
	void threeDigitPinReturns400ValidationError() throws Exception {
		mockMvc.perform(post("/api/v1/accounts")
				.contentType("application/json")
				.content("""
					{"holderName":"Alice","pin":"123"}
					"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	@Test
	void sevenDigitPinReturns400ValidationError() throws Exception {
		mockMvc.perform(post("/api/v1/accounts")
				.contentType("application/json")
				.content("""
					{"holderName":"Alice","pin":"1234567"}
					"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	@Test
	void holderNameLongerThanOneHundredCharactersReturns400() throws Exception {
		String holderName = "a".repeat(101);
		String request = objectMapper.writeValueAsString(
			java.util.Map.of("holderName", holderName, "pin", "1234"));

		mockMvc.perform(post("/api/v1/accounts")
				.contentType("application/json")
				.content(request))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	@Test
	void malformedJsonReturns400ValidationError() throws Exception {
		mockMvc.perform(post("/api/v1/accounts")
				.contentType("application/json")
				.content("{"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}

	@Test
	void wrongTypePathVariableReturns400ValidationError() throws Exception {
		mockMvc.perform(get("/api/v1/accounts/not-a-number"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
	}
}
