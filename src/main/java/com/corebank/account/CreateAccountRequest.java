package com.corebank.account;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateAccountRequest(
	@NotBlank @Size(max = 100) String holderName,
	@NotNull @Pattern(regexp = "\\d{4,6}", message = "PIN must contain 4 to 6 digits") String pin
) {
	@Override
	public String toString() {
		return "CreateAccountRequest{holderName=" + holderName + ", pin=****}";
	}
}
