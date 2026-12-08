package com.corebank.transfer;

import com.corebank.account.Account;
import com.corebank.account.AccountLockedException;
import com.corebank.account.AccountNotFoundException;
import com.corebank.account.AccountRepository;
import com.corebank.account.InvalidPinException;
import com.corebank.common.config.PinProperties;
import com.corebank.common.time.Timestamps;
import com.corebank.ledger.BankTransaction;
import com.corebank.ledger.BankTransactionRepository;
import com.corebank.ledger.BankTransactionType;
import com.corebank.ledger.IdempotencyKeyReusedException;
import com.corebank.ledger.LedgerEntry;
import com.corebank.ledger.LedgerEntryRepository;
import com.corebank.ledger.LedgerEntryType;
import com.corebank.ledger.TransactionResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

@Service
public class TransferService {

	private static final Logger logger = LoggerFactory.getLogger(TransferService.class);

	private final AccountRepository accountRepository;
	private final BankTransactionRepository transactionRepository;
	private final LedgerEntryRepository ledgerEntryRepository;
	private final PasswordEncoder passwordEncoder;
	private final PinProperties pinProperties;
	private final Clock clock;

	public TransferService(
		AccountRepository accountRepository,
		BankTransactionRepository transactionRepository,
		LedgerEntryRepository ledgerEntryRepository,
		PasswordEncoder passwordEncoder,
		PinProperties pinProperties,
		Clock clock
	) {
		this.accountRepository = accountRepository;
		this.transactionRepository = transactionRepository;
		this.ledgerEntryRepository = ledgerEntryRepository;
		this.passwordEncoder = passwordEncoder;
		this.pinProperties = pinProperties;
		this.clock = clock;
	}

	@Transactional(noRollbackFor = {InvalidPinException.class, AccountLockedException.class})
	public TransferResult transfer(TransferRequest request, String idempotencyKey) {
		if (request.fromAccount() == request.toAccount()) {
			throw new SameAccountException();
		}

		Map<Long, Account> lockedAccounts = lockAccountsInAscendingOrder(
			request.fromAccount(), request.toAccount());
		Account source = lockedAccounts.get(request.fromAccount());
		Account destination = lockedAccounts.get(request.toAccount());

		checkPin(source, request.pin());

		var existing = transactionRepository.findByAccountNumberAndIdempotencyKey(
			request.fromAccount(), idempotencyKey);
		if (existing.isPresent()) {
			BankTransaction transaction = existing.get();
			if (transaction.getType() != BankTransactionType.TRANSFER
				|| !Long.valueOf(request.toAccount()).equals(transaction.getCounterpartyAccount())
				|| transaction.getAmountPaise() != request.amountPaise()) {
				throw new IdempotencyKeyReusedException();
			}
			return new TransferResult(TransactionResponse.from(transaction), true);
		}

		if (source.getBalancePaise() < request.amountPaise()) {
			throw new InsufficientFundsException();
		}

		source.debit(request.amountPaise());
		destination.credit(request.amountPaise());
		var now = Timestamps.nowMicros(clock);
		BankTransaction transaction = transactionRepository.saveAndFlush(new BankTransaction(
			BankTransactionType.TRANSFER,
			request.fromAccount(),
			request.toAccount(),
			request.amountPaise(),
			idempotencyKey,
			now
		));
		ledgerEntryRepository.save(new LedgerEntry(
			request.fromAccount(), transaction.getId(), LedgerEntryType.TRANSFER_OUT,
			request.amountPaise(), source.getBalancePaise(), request.toAccount(), now));
		ledgerEntryRepository.save(new LedgerEntry(
			request.toAccount(), transaction.getId(), LedgerEntryType.TRANSFER_IN,
			request.amountPaise(), destination.getBalancePaise(), request.fromAccount(), now));
		logger.info("Transfer completed: transactionId={}, from={}, to={}, amountPaise={}",
			transaction.getId(), request.fromAccount(), request.toAccount(), request.amountPaise());

		return new TransferResult(TransactionResponse.from(transaction), false);
	}

	private Map<Long, Account> lockAccountsInAscendingOrder(long firstNumber, long secondNumber) {
		long smaller = Math.min(firstNumber, secondNumber);
		long larger = Math.max(firstNumber, secondNumber);
		// Both transfer directions lock the smaller account number first, preventing lock cycles.
		Account first = accountRepository.findByAccountNumberForUpdate(smaller)
			.orElseThrow(() -> new AccountNotFoundException(smaller));
		Account second = accountRepository.findByAccountNumberForUpdate(larger)
			.orElseThrow(() -> new AccountNotFoundException(larger));
		Map<Long, Account> accounts = new HashMap<>();
		accounts.put(smaller, first);
		accounts.put(larger, second);
		return accounts;
	}

	private void checkPin(Account source, String pin) {
		var now = Timestamps.nowMicros(clock);
		if (source.isLockedAt(now)) {
			throw new AccountLockedException(source.getLockedUntil());
		}
		if (source.getLockedUntil() != null) {
			source.clearPinFailures();
		}

		if (!passwordEncoder.matches(pin, source.getPinHash())) {
			Duration lockDuration = Duration.ofMinutes(pinProperties.lockMinutes());
			source.registerFailedPin(pinProperties.maxAttempts(), lockDuration, now);
			if (source.getLockedUntil() != null) {
				throw new AccountLockedException(source.getLockedUntil());
			}
			throw new InvalidPinException(pinProperties.maxAttempts() - source.getFailedPinAttempts());
		}

		source.clearPinFailures();
	}
}
