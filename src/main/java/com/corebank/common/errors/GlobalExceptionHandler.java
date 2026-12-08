package com.corebank.common.errors;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

	@ExceptionHandler(BankException.class)
	public ProblemDetail handleBankException(BankException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
			exception.getStatus(), exception.getMessage());
		problem.setProperty("code", exception.getCode());
		exception.getProperties().forEach(problem::setProperty);
		return problem;
	}

	@Override
	protected ResponseEntity<Object> handleMethodArgumentNotValid(
		MethodArgumentNotValidException exception,
		HttpHeaders headers,
		HttpStatusCode status,
		WebRequest request
	) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
			HttpStatus.BAD_REQUEST, "Request validation failed");
		problem.setProperty("code", "VALIDATION_ERROR");
		problem.setProperty("errors", exception.getBindingResult().getFieldErrors().stream()
			.map(error -> error.getField() + ": " + error.getDefaultMessage())
			.toList());
		return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(problem);
	}

	@Override
	protected ResponseEntity<Object> handleHttpMessageNotReadable(
		HttpMessageNotReadableException exception,
		HttpHeaders headers,
		HttpStatusCode status,
		WebRequest request
	) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
			HttpStatus.BAD_REQUEST, "Malformed JSON request");
		problem.setProperty("code", "VALIDATION_ERROR");
		return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(problem);
	}

	@Override
	protected ResponseEntity<Object> handleServletRequestBindingException(
		ServletRequestBindingException exception,
		HttpHeaders headers,
		HttpStatusCode status,
		WebRequest request
	) {
		if (exception instanceof MissingRequestHeaderException) {
			return validationError("Required request header is missing");
		}
		return super.handleServletRequestBindingException(exception, headers, status, request);
	}

	@Override
	protected ResponseEntity<Object> handleHandlerMethodValidationException(
		HandlerMethodValidationException exception,
		HttpHeaders headers,
		HttpStatusCode status,
		WebRequest request
	) {
		return validationError("Request validation failed");
	}

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	public ProblemDetail handleTypeMismatch(MethodArgumentTypeMismatchException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
			HttpStatus.BAD_REQUEST, "Invalid path or query parameter");
		problem.setProperty("code", "VALIDATION_ERROR");
		return problem;
	}

	@ExceptionHandler({DataIntegrityViolationException.class, PessimisticLockingFailureException.class})
	public ResponseEntity<ProblemDetail> handleConcurrentUpdate(RuntimeException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
			HttpStatus.CONFLICT, "Concurrent update; retry with the SAME Idempotency-Key");
		problem.setProperty("code", "CONCURRENT_UPDATE");
		return ResponseEntity.status(HttpStatus.CONFLICT).body(problem);
	}

	@ExceptionHandler(Exception.class)
	public ProblemDetail handleUnexpected(Exception exception) {
		logger.error("Unhandled exception", exception);
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
			HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred");
		problem.setProperty("code", "INTERNAL_ERROR");
		return problem;
	}

	private ResponseEntity<Object> validationError(String detail) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
		problem.setProperty("code", "VALIDATION_ERROR");
		return ResponseEntity.badRequest().body(problem);
	}
}
