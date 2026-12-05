package com.corebank.common.errors;

import org.springframework.http.HttpStatus;

import java.util.Map;

public abstract class BankException extends RuntimeException {
	private final HttpStatus status;
	private final String code;
	private final Map<String, Object> properties;

	protected BankException(HttpStatus status, String code, String message) {
		this(status, code, message, Map.of());
	}

	protected BankException(HttpStatus status, String code, String message, Map<String, Object> properties) {
		super(message);
		this.status = status;
		this.code = code;
		this.properties = properties;
	}

	public HttpStatus getStatus() {
		return status;
	}

	public String getCode() {
		return code;
	}

	public Map<String, Object> getProperties() {
		return properties;
	}
}
