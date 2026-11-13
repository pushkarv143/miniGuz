package com.miniGaj.com.files;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Accepts uploads for the business modules. Each upload is checked (type from the
 * bytes, size limit), stored under a generated key and recorded with its SHA-256.
 * Callers decide who may read a file; this service never exposes files on its own.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileService {

	private static final DateTimeFormatter KEY_PREFIX = DateTimeFormatter.ofPattern("yyyy/MM").withZone(ZoneOffset.UTC);

	private final StoredFileRepository repository;
	private final FileStorage storage;
	private final Clock clock;

	/** An opened file: stream it to the client, then close it. */
	public record OpenedFile(StoredFile file, InputStream content) {
	}

	/**
	 * @param allowed  accepted kinds (checked against the content)
	 * @param maxBytes size limit for this purpose
	 */
	@Transactional
	public StoredFile store(MultipartFile upload, String purpose, Long ownerUserId, Set<FileKind> allowed, long maxBytes) {
		if (upload == null || upload.isEmpty()) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "A file is required");
		}
		if (upload.getSize() > maxBytes) {
			throw new ApiException(ErrorCode.FILE_TOO_LARGE, "File is larger than " + (maxBytes / (1024 * 1024)) + " MB",
					Map.of("maxBytes", maxBytes));
		}
		try (InputStream raw = new BufferedInputStream(upload.getInputStream())) {
			raw.mark(32);
			byte[] head = raw.readNBytes(16);
			raw.reset();
			FileKind kind = FileKind.detect(head).filter(allowed::contains).orElseThrow(() -> new ApiException(
					ErrorCode.FILE_REJECTED, "Allowed file types: " + allowed.stream().map(FileKind::extension)
							.sorted().collect(Collectors.joining(", "))));

			UUID id = UUID.randomUUID();
			String key = KEY_PREFIX.format(clock.instant()) + "/" + id + "." + kind.extension();
			MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
			try (DigestInputStream digesting = new DigestInputStream(raw, sha256)) {
				storage.put(key, digesting, upload.getSize(), kind.mimeType());
			}
			deleteBytesOnRollback(key);

			StoredFile file = new StoredFile();
			file.setId(id);
			file.setOwnerUserId(ownerUserId);
			file.setPurpose(purpose);
			file.setOriginalName(safeName(upload.getOriginalFilename()));
			file.setContentType(kind.mimeType());
			file.setSizeBytes(upload.getSize());
			file.setSha256(HexFormat.of().formatHex(sha256.digest()));
			file.setStorageKey(key);
			file.setCreatedAt(clock.instant());
			return repository.save(file);
		} catch (IOException e) {
			throw new UncheckedIOException("Could not store upload", e);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	/** @throws ApiException NOT_FOUND for unknown or deleted files */
	@Transactional(readOnly = true)
	public StoredFile get(UUID id) {
		return repository.findById(id).filter(f -> f.getDeletedAt() == null)
				.orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "File not found"));
	}

	/** Opens the bytes. Call only after the owning module checked access. */
	public OpenedFile open(UUID id) {
		StoredFile file = get(id);
		try {
			return new OpenedFile(file, storage.open(file.getStorageKey()));
		} catch (IOException e) {
			throw new UncheckedIOException("Stored file is missing: " + id, e);
		}
	}

	/** Soft delete now, bytes removed after commit. */
	@Transactional
	public void delete(UUID id) {
		StoredFile file = get(id);
		Instant now = clock.instant();
		file.setDeletedAt(now);
		String key = file.getStorageKey();
		runAfterCommit(() -> {
			try {
				storage.delete(key);
			} catch (IOException e) {
				log.warn("Could not delete stored bytes {}: {}", key, e.getMessage());
			}
		});
	}

	/** A failed transaction must not leave orphaned bytes behind. */
	private void deleteBytesOnRollback(String key) {
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			return;
		}
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCompletion(int status) {
				if (status != STATUS_COMMITTED) {
					try {
						storage.delete(key);
					} catch (IOException e) {
						log.warn("Could not clean up {} after rollback: {}", key, e.getMessage());
					}
				}
			}
		});
	}

	private static void runAfterCommit(Runnable action) {
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					action.run();
				}
			});
		} else {
			action.run();
		}
	}

	/** Display name only (never used as a path). */
	static String safeName(String original) {
		if (original == null || original.isBlank()) {
			return null;
		}
		String name = original.replace('\\', '/');
		name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9._ -]", "_");
		return name.length() > 200 ? name.substring(name.length() - 200) : name;
	}
}
