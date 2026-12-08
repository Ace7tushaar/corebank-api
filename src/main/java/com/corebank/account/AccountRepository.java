package com.corebank.account;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountRepository extends JpaRepository<Account, Long> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select account from Account account where account.accountNumber = :accountNumber")
	java.util.Optional<Account> findByAccountNumberForUpdate(@Param("accountNumber") long accountNumber);
}
