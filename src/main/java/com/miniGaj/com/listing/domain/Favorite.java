package com.miniGaj.com.listing.domain;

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

/** A listing a customer saved. */
@Getter
@Setter
@Entity
@Table(name = "favorites")
@IdClass(Favorite.Key.class)
public class Favorite {

	@Id
	private Long userId;

	@Id
	private Long listingId;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@NoArgsConstructor
	@EqualsAndHashCode
	public static class Key implements Serializable {
		private static final long serialVersionUID = 1L;
		private Long userId;
		private Long listingId;

		public Key(Long userId, Long listingId) {
			this.userId = userId;
			this.listingId = listingId;
		}
	}
}
