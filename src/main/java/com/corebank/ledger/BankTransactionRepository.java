package com.corebank.ledger;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface BankTransactionRepository extends JpaRepository<BankTransaction, UUID> {
	Optional<BankTransaction> findByAccountNumberAndIdempotencyKey(long accountNumber, String idempotencyKey);

	long countByAccountNumberAndIdempotencyKey(long accountNumber, String idempotencyKey);
}
