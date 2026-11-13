package com.miniGaj.com.property.service;

import java.time.Clock;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.miniGaj.com.common.crypto.FieldEncryptor;
import com.miniGaj.com.files.FileKind;
import com.miniGaj.com.files.FileService;
import com.miniGaj.com.files.StoredFile;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.service.AuditService;
import com.miniGaj.com.property.PropertyEnums.DocumentStatus;
import com.miniGaj.com.property.PropertyEnums.DocumentType;
import com.miniGaj.com.property.PropertyEnums.IdDocumentKind;
import com.miniGaj.com.property.PropertyEnums.PlotStatus;
import com.miniGaj.com.property.domain.Plot;
import com.miniGaj.com.property.domain.PlotDocument;
import com.miniGaj.com.property.domain.PlotDocumentRepository;
import com.miniGaj.com.property.web.PlotDtos.DocumentView;
import com.miniGaj.com.property.web.PlotDtos.IdNumberView;

import lombok.RequiredArgsConstructor;

/**
 * KYC documents of a plot (the original basic / full KYC uploads). Files go through
 * {@link FileService} (type checked from the content); identity numbers are stored
 * encrypted and shown masked; every download and every reveal is audited.
 */
@Service
@RequiredArgsConstructor
public class PlotDocumentService {

	static final Set<FileKind> DOCUMENT_KINDS = EnumSet.of(FileKind.PDF, FileKind.JPEG, FileKind.PNG, FileKind.WEBP);
	static final long MAX_DOCUMENT_BYTES = 10L * 1024 * 1024;
	static final int MAX_DOCUMENTS = 30;

	private final PlotAccess access;
	private final PlotService plotService;
	private final PlotDocumentRepository documentRepository;
	private final FileService fileService;
	private final FieldEncryptor encryptor;
	private final AuditService auditService;
	private final Clock clock;

	@Transactional
	public DocumentView upload(UUID plotId, DocumentType type, MultipartFile file, IdDocumentKind idKind, String idNumber) {
		Plot plot = access.loadForUpdate(plotId);
		access.require(PermissionCodes.PROPERTY_UPDATE, plot);
		if (!plot.getStatus().isEditable()) {
			throw new ApiException(ErrorCode.CONFLICT, "Documents can only be added while the plot is DRAFT or REJECTED");
		}
		if (documentRepository.findByPlotIdOrderByIdAsc(plot.getId()).size() >= MAX_DOCUMENTS) {
			throw new ApiException(ErrorCode.LIMIT_REACHED, "At most " + MAX_DOCUMENTS + " documents per plot");
		}
		PlotDocument document = new PlotDocument();
		if (type == DocumentType.IDENTITY_PROOF) {
			String normalized = IdDocumentKind.normalize(idNumber);
			if (idKind == null || !idKind.isValid(normalized)) {
				throw new ApiException(ErrorCode.VALIDATION_FAILED, "A valid identity number is required for an identity proof",
						java.util.List.of(Map.of("field", "idNumber", "message", "must be a valid "
								+ (idKind == null ? "AADHAAR / PAN / PASSPORT / VOTER_ID / DRIVING_LICENCE" : idKind) + " number")));
			}
			document.setIdDocumentKind(idKind);
			document.setIdNumberEncrypted(encryptor.encrypt(normalized));
			document.setIdNumberLast4(normalized.substring(normalized.length() - 4));
		}
		Long caller = PlotAccess.callerId();
		StoredFile stored = fileService.store(file, "KYC_DOCUMENT", caller, DOCUMENT_KINDS, MAX_DOCUMENT_BYTES);
		document.setPlotId(plot.getId());
		document.setType(type);
		document.setFileId(stored.getId());
		document.setUploadedBy(caller);
		document.setCreatedAt(clock.instant());
		document = documentRepository.save(document);
		auditService.record(caller, AuditAction.DOCUMENT_UPLOADED, "PLOT", plot.getPlotCode(), null,
				Map.of("documentId", document.getId(), "type", type));
		return plotService.documentView(document);
	}

	@Transactional
	public void delete(UUID plotId, Long documentId) {
		Plot plot = access.loadForUpdate(plotId);
		access.require(PermissionCodes.PROPERTY_UPDATE, plot);
		if (!plot.getStatus().isEditable()) {
			throw new ApiException(ErrorCode.CONFLICT, "Documents can only be removed while the plot is DRAFT or REJECTED");
		}
		PlotDocument document = load(plot, documentId);
		documentRepository.delete(document);
		fileService.delete(document.getFileId());
		auditService.record(PlotAccess.callerId(), AuditAction.DOCUMENT_DELETED, "PLOT", plot.getPlotCode(), null,
				Map.of("documentId", documentId, "type", document.getType()));
	}

	/** Opens the file for download (owner side or reviewer). Audited. */
	@Transactional
	public FileService.OpenedFile download(UUID plotId, Long documentId) {
		Plot plot = access.load(plotId);
		access.requireRead(plot);
		PlotDocument document = load(plot, documentId);
		auditService.record(PlotAccess.callerId(), AuditAction.DOCUMENT_DOWNLOADED, "PLOT", plot.getPlotCode(), null,
				Map.of("documentId", documentId, "type", document.getType()));
		return fileService.open(document.getFileId());
	}

	/** The full identity number, for reviewers comparing it with the document. Audited. */
	@Transactional
	public IdNumberView revealIdNumber(UUID plotId, Long documentId) {
		Plot plot = access.load(plotId);
		access.requireReviewer(plot);
		PlotDocument document = load(plot, documentId);
		if (document.getIdNumberEncrypted() == null) {
			throw new ApiException(ErrorCode.NOT_FOUND, "This document has no identity number");
		}
		auditService.record(PlotAccess.callerId(), AuditAction.ID_NUMBER_REVEALED, "PLOT", plot.getPlotCode(), null,
				Map.of("documentId", documentId, "kind", document.getIdDocumentKind()));
		return new IdNumberView(document.getIdDocumentKind(), encryptor.decrypt(document.getIdNumberEncrypted()));
	}

	/** Reviewer accepts or rejects one document while the plot is under verification. */
	@Transactional
	public DocumentView review(UUID plotId, Long documentId, DocumentStatus status, String note) {
		Plot plot = access.loadForUpdate(plotId);
		access.requireReviewer(plot);
		if (plot.getStatus() != PlotStatus.KYC_SUBMITTED) {
			throw new ApiException(ErrorCode.CONFLICT, "Documents are reviewed while the plot is KYC_SUBMITTED");
		}
		if (status == DocumentStatus.PENDING) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "status must be ACCEPTED or REJECTED");
		}
		if (status == DocumentStatus.REJECTED && (note == null || note.isBlank())) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "Say why the document is rejected (note)");
		}
		PlotDocument document = load(plot, documentId);
		document.setStatus(status);
		document.setReviewNote(note == null || note.isBlank() ? null : note.trim());
		document.setReviewedBy(PlotAccess.callerId());
		document.setReviewedAt(clock.instant());
		auditService.record(PlotAccess.callerId(), AuditAction.DOCUMENT_REVIEWED, "PLOT", plot.getPlotCode(), null,
				Map.of("documentId", documentId, "status", status));
		return plotService.documentView(document);
	}

	private PlotDocument load(Plot plot, Long documentId) {
		return documentRepository.findByIdAndPlotId(documentId, plot.getId())
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Document not found"));
	}
}
