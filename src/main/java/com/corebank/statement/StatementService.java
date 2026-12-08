package com.corebank.statement;

import com.corebank.account.AccountNotFoundException;
import com.corebank.account.AccountRepository;
import com.corebank.ledger.LedgerEntry;
import com.corebank.ledger.LedgerEntryRepository;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class StatementService {

	private final AccountRepository accountRepository;
	private final LedgerEntryRepository ledgerEntryRepository;

	public StatementService(
		AccountRepository accountRepository,
		LedgerEntryRepository ledgerEntryRepository
	) {
		this.accountRepository = accountRepository;
		this.ledgerEntryRepository = ledgerEntryRepository;
	}

	@Transactional(readOnly = true)
	public StatementResponse getStatement(long accountNumber, int limit, Long cursor) {
		if (!accountRepository.existsById(accountNumber)) {
			throw new AccountNotFoundException(accountNumber);
		}

		int fetchSize = limit + 1;
		List<LedgerEntry> entries = cursor == null
			? ledgerEntryRepository.findByAccountNumberOrderByIdDesc(
				accountNumber, Limit.of(fetchSize))
			: ledgerEntryRepository.findByAccountNumberAndIdLessThanOrderByIdDesc(
				accountNumber, cursor, Limit.of(fetchSize));

		boolean hasMore = entries.size() > limit;
		List<LedgerEntry> page = hasMore ? entries.subList(0, limit) : entries;
		List<StatementItem> items = page.stream().map(StatementItem::from).toList();
		Long nextCursor = hasMore ? items.getLast().entryId() : null;
		return new StatementResponse(accountNumber, items, nextCursor, hasMore);
	}
}
