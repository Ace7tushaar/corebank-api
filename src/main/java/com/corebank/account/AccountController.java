package com.corebank.account;

import com.corebank.ledger.DepositRequest;
import com.corebank.ledger.DepositResult;
import com.corebank.ledger.DepositService;
import com.corebank.ledger.TransactionResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts")
public class AccountController {

	private final AccountService accountService;
	private final DepositService depositService;

	public AccountController(AccountService accountService, DepositService depositService) {
		this.accountService = accountService;
		this.depositService = depositService;
	}

	@PostMapping
	public ResponseEntity<AccountResponse> create(@Valid @RequestBody CreateAccountRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(accountService.create(request));
	}

	@GetMapping("/{accountNumber}")
	public AccountResponse get(@PathVariable long accountNumber) {
		return accountService.get(accountNumber);
	}

	@PostMapping("/{accountNumber}/deposits")
	public ResponseEntity<TransactionResponse> deposit(
		@PathVariable long accountNumber,
		@RequestHeader("Idempotency-Key")
		@Pattern(regexp = "[A-Za-z0-9_-]{8,64}", message = "Idempotency-Key must be 8 to 64 valid characters")
		String idempotencyKey,
		@Valid @RequestBody DepositRequest request
	) {
		DepositResult result = depositService.deposit(accountNumber, idempotencyKey, request.amountPaise());
		ResponseEntity.BodyBuilder response = ResponseEntity.status(
			result.replayed() ? HttpStatus.OK : HttpStatus.CREATED);
		if (result.replayed()) {
			response.header("Idempotent-Replayed", "true");
		}
		return response.body(result.transaction());
	}
}
