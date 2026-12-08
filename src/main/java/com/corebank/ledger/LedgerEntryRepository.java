package com.corebank.ledger;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {
	long countByAccountNumber(long accountNumber);

	List<LedgerEntry> findByAccountNumberOrderByIdAsc(long accountNumber);

	List<LedgerEntry> findByAccountNumberOrderByIdDesc(long accountNumber, Limit limit);

	List<LedgerEntry> findByAccountNumberAndIdLessThanOrderByIdDesc(
		long accountNumber, long cursor, Limit limit
	);

	List<LedgerEntry> findByTransactionId(UUID transactionId);
}
