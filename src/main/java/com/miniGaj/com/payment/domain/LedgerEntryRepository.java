package com.miniGaj.com.payment.domain;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

	/** Per account: total debits and credits. */
	@Query("select e.accountCode, sum(e.debit), sum(e.credit) from LedgerEntry e group by e.accountCode order by e.accountCode")
	List<Object[]> totalsByAccount();

	List<LedgerEntry> findByBookingIdOrderByIdAsc(Long bookingId);
}
