package com.miniGaj.com.payment.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.payment.domain.LedgerEntry;
import com.miniGaj.com.payment.domain.LedgerEntryRepository;

import lombok.RequiredArgsConstructor;

/**
 * Double-entry bookkeeping. Every money movement is one journal whose debits equal its
 * credits; nothing is ever updated or deleted. Account balances are sums.
 */
@Service
@RequiredArgsConstructor
public class LedgerService {

	public static final String GATEWAY_CLEARING = "GATEWAY_CLEARING";
	public static final String BANK = "BANK";
	public static final String BUYER_ADVANCES = "BUYER_ADVANCES";
	public static final String SELLER_PAYABLE = "SELLER_PAYABLE";
	public static final String COMMISSION_PAYABLE = "COMMISSION_PAYABLE";
	public static final String PLATFORM_REVENUE = "PLATFORM_REVENUE";
	public static final String COMMISSION_EXPENSE = "COMMISSION_EXPENSE";

	private final LedgerEntryRepository repository;
	private final Clock clock;

	/** References the journal is about (any may be null). */
	public record Refs(Long bookingId, Long paymentId, Long commissionId) {
	}

	public record AccountBalance(String account, BigDecimal debits, BigDecimal credits, BigDecimal balance) {
	}

	/** A journal under construction: {@code debit(...)} / {@code credit(...)}, then {@link #post()}. */
	public final class Journal {
		private final String memo;
		private final Refs refs;
		private final List<LedgerEntry> lines = new ArrayList<>();

		private Journal(String memo, Refs refs) {
			this.memo = memo;
			this.refs = refs;
		}

		public Journal debit(String account, BigDecimal amount) {
			return line(account, amount, BigDecimal.ZERO);
		}

		public Journal credit(String account, BigDecimal amount) {
			return line(account, BigDecimal.ZERO, amount);
		}

		private Journal line(String account, BigDecimal debit, BigDecimal credit) {
			if (debit.signum() == 0 && credit.signum() == 0) {
				return this; // zero lines carry no information
			}
			LedgerEntry entry = new LedgerEntry();
			entry.setAccountCode(account);
			entry.setDebit(debit);
			entry.setCredit(credit);
			entry.setBookingId(refs.bookingId());
			entry.setPaymentId(refs.paymentId());
			entry.setCommissionId(refs.commissionId());
			entry.setMemo(memo.length() > 200 ? memo.substring(0, 200) : memo);
			lines.add(entry);
			return this;
		}

		/**
		 * Saves the journal in the caller's transaction.
		 *
		 * @throws IllegalStateException if it does not balance (a bug, never user input)
		 */
		public UUID post() {
			BigDecimal debits = lines.stream().map(LedgerEntry::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
			BigDecimal credits = lines.stream().map(LedgerEntry::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
			if (debits.compareTo(credits) != 0 || lines.isEmpty()) {
				throw new IllegalStateException("Unbalanced journal '" + memo + "': " + debits + " vs " + credits);
			}
			UUID journalId = UUID.randomUUID();
			lines.forEach(l -> {
				l.setJournalId(journalId);
				l.setCreatedAt(clock.instant());
			});
			repository.saveAll(lines);
			return journalId;
		}
	}

	public Journal journal(String memo, Refs refs) {
		return new Journal(memo, refs);
	}

	/** True when no journal with a memo starting with {@code memoPrefix} was posted for the booking. */
	@Transactional(readOnly = true)
	public boolean isEmptyFor(Long bookingId, String memoPrefix) {
		return repository.findByBookingIdOrderByIdAsc(bookingId).stream().noneMatch(e -> e.getMemo().startsWith(memoPrefix));
	}

	/** Every account's totals; assets / expenses are debit-normal, the rest credit-normal. */
	@Transactional(readOnly = true)
	public List<AccountBalance> balances() {
		return repository.totalsByAccount().stream().map(row -> {
			String account = (String) row[0];
			BigDecimal debit = (BigDecimal) row[1];
			BigDecimal credit = (BigDecimal) row[2];
			boolean debitNormal = account.equals(GATEWAY_CLEARING) || account.equals(BANK)
					|| account.equals(COMMISSION_EXPENSE);
			return new AccountBalance(account, debit, credit, debitNormal ? debit.subtract(credit) : credit.subtract(debit));
		}).toList();
	}
}
