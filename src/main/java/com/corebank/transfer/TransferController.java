package com.corebank.transfer;

import com.corebank.ledger.TransactionResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/transfers")
public class TransferController {

	private final TransferService transferService;

	public TransferController(TransferService transferService) {
		this.transferService = transferService;
	}

	@PostMapping
	public ResponseEntity<TransactionResponse> transfer(
		@RequestHeader("Idempotency-Key")
		@Pattern(regexp = "[A-Za-z0-9_-]{8,64}", message = "Idempotency-Key must be 8 to 64 valid characters")
		String idempotencyKey,
		@Valid @RequestBody TransferRequest request
	) {
		TransferResult result = transferService.transfer(request, idempotencyKey);
		ResponseEntity.BodyBuilder response = ResponseEntity.status(
			result.replayed() ? HttpStatus.OK : HttpStatus.CREATED);
		if (result.replayed()) {
			response.header("Idempotent-Replayed", "true");
		}
		return response.body(result.transaction());
	}
}
