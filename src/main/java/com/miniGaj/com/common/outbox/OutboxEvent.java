package com.miniGaj.com.common.outbox;

import java.time.Instant;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "outbox_events")
public class OutboxEvent {

	public static final String PENDING = "PENDING";
	public static final String DONE = "DONE";
	/** Gave up after the last retry; needs a human (see the admin outbox view / logs). */
	public static final String DEAD = "DEAD";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 60)
	private String eventType;

	@Column(nullable = false, length = 40)
	private String aggregateType;

	@Column(nullable = false, length = 64)
	private String aggregateId;

	/** JSON object. */
	@JdbcTypeCode(SqlTypes.JSON)
	@Column(nullable = false, columnDefinition = "jsonb")
	private String payload;

	@Column(nullable = false, length = 10)
	private String status = PENDING;

	@Column(nullable = false)
	private int attempts;

	@Column(nullable = false)
	private Instant nextAttemptAt;

	@Column(length = 1000)
	private String lastError;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	private Instant processedAt;
}
