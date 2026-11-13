package com.miniGaj.com.iam.entity;

import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;

import com.miniGaj.com.iam.enums.LoginMethod;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "login_attempts")
public class LoginAttempt {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** Null when the email did not match any user. */
	private Long userId;

	@Column(length = 254)
	private String email;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private LoginMethod loginMethod;

	@Column(nullable = false)
	private boolean success;

	@Column(length = 40)
	private String failureReason;

	@Column(length = 45)
	private String ipAddress;

	@Column(length = 512)
	private String userAgent;

	@CreationTimestamp
	@Column(nullable = false, updatable = false)
	private Instant createdAt;
}
