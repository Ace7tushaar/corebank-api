package com.corebank.statement;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts/{accountNumber}/statement")
public class StatementController {

	private final StatementService statementService;

	public StatementController(StatementService statementService) {
		this.statementService = statementService;
	}

	@GetMapping
	public StatementResponse getStatement(
		@PathVariable long accountNumber,
		@RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit,
		@RequestParam(required = false) @Positive Long cursor
	) {
		return statementService.getStatement(accountNumber, limit, cursor);
	}
}
