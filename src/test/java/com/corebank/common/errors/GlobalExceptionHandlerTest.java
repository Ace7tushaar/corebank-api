package com.corebank.common.errors;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

	private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

	@Test
	void dataIntegrityFailureReturnsSanitizedConflictDetail() {
		assertConcurrentUpdate(handler.handleConcurrentUpdate(
			new DataIntegrityViolationException("database constraint detail")));
	}

	@Test
	void pessimisticLockFailureReturnsSanitizedConflictDetail() {
		assertConcurrentUpdate(handler.handleConcurrentUpdate(
			new PessimisticLockingFailureException("database lock detail")));
	}

	private void assertConcurrentUpdate(
		org.springframework.http.ResponseEntity<ProblemDetail> response
	) {
		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
		assertThat(response.getBody().getProperties()).containsEntry("code", "CONCURRENT_UPDATE");
		assertThat(response.getBody().getDetail()).contains("retry with the SAME Idempotency-Key");
		assertThat(response.getBody().getDetail()).doesNotContain("database");
	}
}
