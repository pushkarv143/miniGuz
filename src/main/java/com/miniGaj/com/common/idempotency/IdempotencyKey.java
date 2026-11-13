package com.miniGaj.com.common.idempotency;

import java.io.Serializable;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "idempotency_keys")
@IdClass(IdempotencyKey.Id.class)
public class IdempotencyKey {

	@jakarta.persistence.Id
	private Long userId;

	@jakarta.persistence.Id
	@Column(name = "idempotency_key", length = 100)
	private String idempotencyKey;

	@Column(nullable = false, length = 64)
	private String requestHash;

	@Column(nullable = false, length = 12)
	private String status;

	private String responseBody;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@NoArgsConstructor
	@EqualsAndHashCode
	public static class Id implements Serializable {
		private static final long serialVersionUID = 1L;
		private Long userId;
		private String idempotencyKey;

		public Id(Long userId, String idempotencyKey) {
			this.userId = userId;
			this.idempotencyKey = idempotencyKey;
		}
	}
}
