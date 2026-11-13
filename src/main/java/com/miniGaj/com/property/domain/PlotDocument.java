package com.miniGaj.com.property.domain;

import java.time.Instant;
import java.util.UUID;

import com.miniGaj.com.property.PropertyEnums.DocumentStatus;
import com.miniGaj.com.property.PropertyEnums.DocumentType;
import com.miniGaj.com.property.PropertyEnums.IdDocumentKind;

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

/** One KYC document of a plot (the file is in the files module). */
@Getter
@Setter
@Entity
@Table(name = "plot_documents")
public class PlotDocument {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long plotId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 30)
	private DocumentType type;

	@Column(nullable = false)
	private UUID fileId;

	@Enumerated(EnumType.STRING)
	@Column(length = 20)
	private IdDocumentKind idDocumentKind;

	/** AES-GCM ciphertext of the identity number (FieldEncryptor). */
	private String idNumberEncrypted;

	@Column(name = "id_number_last4", length = 4)
	private String idNumberLast4;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private DocumentStatus status = DocumentStatus.PENDING;

	@Column(length = 500)
	private String reviewNote;

	private Long reviewedBy;

	private Instant reviewedAt;

	private Long uploadedBy;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;
}
