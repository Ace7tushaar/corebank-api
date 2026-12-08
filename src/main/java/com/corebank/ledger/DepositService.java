package com.corebank.ledger;

import com.corebank.account.Account;
import com.corebank.account.AccountNotFoundException;
import com.corebank.account.AccountRepository;
import com.corebank.common.time.Timestamps;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

@Service
public class DepositService {

	private final AccountRepository accountRepository;
	private final BankTransactionRepository transactionRepository;
	private final LedgerEntryRepository ledgerEntryRepository;
	private final Clock clock;

	public DepositService(
		AccountRepository accountRepository,
		BankTransactionRepository transactionRepository,
		LedgerEntryRepository ledgerEntryRepository,
		Clock clock
	) {
		this.accountRepository = accountRepository;
		this.transactionRepository = transactionRepository;
		this.ledgerEntryRepository = ledgerEntryRepository;
		this.clock = clock;
	}

	@Transactional
	public DepositResult deposit(long accountNumber, String idempotencyKey, long amountPaise) {
		Account account = accountRepository.findByAccountNumberForUpdate(accountNumber)
			.orElseThrow(() -> new AccountNotFoundException(accountNumber));

		var existing = transactionRepository.findByAccountNumberAndIdempotencyKey(accountNumber, idempotencyKey);
		if (existing.isPresent()) {
			BankTransaction transaction = existing.get();
			if (transaction.getType() != BankTransactionType.DEPOSIT
				|| transaction.getCounterpartyAccount() != null
				|| transaction.getAmountPaise() != amountPaise) {
				throw new IdempotencyKeyReusedException();
			}
			return new DepositResult(TransactionResponse.from(transaction), true);
		}

		account.credit(amountPaise);
		var now = Timestamps.nowMicros(clock);
		BankTransaction transaction = transactionRepository.saveAndFlush(new BankTransaction(
			BankTransactionType.DEPOSIT, accountNumber, null, amountPaise, idempotencyKey, now));
		ledgerEntryRepository.save(new LedgerEntry(
			accountNumber, transaction.getId(), LedgerEntryType.DEPOSIT, amountPaise,
			account.getBalancePaise(), null, now));

		return new DepositResult(TransactionResponse.from(transaction), false);
	}
}
