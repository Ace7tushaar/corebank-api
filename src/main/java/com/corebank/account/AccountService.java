package com.corebank.account;

import com.corebank.common.time.Timestamps;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

@Service
public class AccountService {

	private final AccountRepository accountRepository;
	private final PasswordEncoder passwordEncoder;
	private final Clock clock;

	public AccountService(
		AccountRepository accountRepository,
		PasswordEncoder passwordEncoder,
		Clock clock
	) {
		this.accountRepository = accountRepository;
		this.passwordEncoder = passwordEncoder;
		this.clock = clock;
	}

	@Transactional
	public AccountResponse create(CreateAccountRequest request) {
		String pinHash = passwordEncoder.encode(request.pin());
		Account account = new Account(request.holderName().trim(), pinHash, Timestamps.nowMicros(clock));
		Account saved = accountRepository.save(account);
		return toResponse(saved);
	}

	@Transactional(readOnly = true)
	public AccountResponse get(long accountNumber) {
		Account account = accountRepository.findById(accountNumber)
			.orElseThrow(() -> new AccountNotFoundException(accountNumber));
		return toResponse(account);
	}

	private AccountResponse toResponse(Account account) {
		return new AccountResponse(
			account.getAccountNumber(),
			account.getHolderName(),
			account.getBalancePaise(),
			account.getCreatedAt()
		);
	}
}
