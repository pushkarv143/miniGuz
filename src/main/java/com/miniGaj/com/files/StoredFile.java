package com.miniGaj.com.files;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** Metadata of one uploaded file; the bytes are in {@link FileStorage} under {@link #storageKey}. */
@Getter
@Setter
@Entity
@Table(name = "stored_files")
public class StoredFile {

	@Id
	private UUID id;

	private Long ownerUserId;

	@Column(nullable = false, length = 30)
	private String purpose;

	private String originalName;

	/** Detected from the content, never taken from the client. */
	@Column(nullable = false, length = 100)
	private String contentType;

	@Column(nullable = false)
	private long sizeBytes;

	@Column(nullable = false, length = 64)
	private String sha256;

	@Column(nullable = false, length = 300)
	private String storageKey;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	private Instant deletedAt;
}
