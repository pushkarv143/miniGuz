package com.miniGaj.com.iam.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A refresh token already rotated out. Seeing it again means replay - revoke the session. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "rotated_refresh_tokens")
public class RotatedRefreshToken {

	@Id
	@Column(length = 64)
	private String tokenHash;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "session_id", nullable = false)
	private UserSession session;

	@Column(nullable = false)
	private Instant rotatedAt;

	public RotatedRefreshToken(String tokenHash, UserSession session, Instant rotatedAt) {
		this.tokenHash = tokenHash;
		this.session = session;
		this.rotatedAt = rotatedAt;
	}
}
