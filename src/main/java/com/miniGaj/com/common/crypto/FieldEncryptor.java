package com.miniGaj.com.common.crypto;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Column-level encryption for personal identifiers (Aadhaar, PAN, bank account...):
 * AES-256-GCM with a random 96-bit nonce per value, so equal plaintexts give
 * different ciphertexts and any tampering is detected. Stored as
 * {@code v1:base64(nonce || ciphertext+tag)}; the version prefix allows key rotation.
 *
 * <p>The key comes from {@code DATA_ENCRYPTION_KEY} (base64, 32 bytes), kept in a
 * secret manager / KMS - never in the database or the repository.
 */
@Component
public class FieldEncryptor {

	private static final String VERSION = "v1:";
	private static final int NONCE_BYTES = 12;
	private static final int TAG_BITS = 128;
	private static final SecureRandom RANDOM = new SecureRandom();

	private final SecretKey key;

	public FieldEncryptor(@Value("${security.data-encryption-key:}") String base64Key) {
		if (base64Key == null || base64Key.isBlank()) {
			this.key = null; // encryption features refuse to work rather than store plaintext
			return;
		}
		byte[] bytes = Base64.getDecoder().decode(base64Key.trim());
		if (bytes.length != 32) {
			throw new IllegalStateException("DATA_ENCRYPTION_KEY must be 32 bytes (base64), got " + bytes.length);
		}
		this.key = new SecretKeySpec(bytes, "AES");
	}

	public String encrypt(String plaintext) {
		if (plaintext == null) {
			return null;
		}
		try {
			byte[] nonce = new byte[NONCE_BYTES];
			RANDOM.nextBytes(nonce);
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.ENCRYPT_MODE, requireKey(), new GCMParameterSpec(TAG_BITS, nonce));
			byte[] sealed = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
			return VERSION + Base64.getEncoder().encodeToString(ByteBuffer.allocate(nonce.length + sealed.length)
					.put(nonce).put(sealed).array());
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException("Encryption failed", e);
		}
	}

	public String decrypt(String stored) {
		if (stored == null) {
			return null;
		}
		if (!stored.startsWith(VERSION)) {
			throw new IllegalStateException("Unknown encryption version");
		}
		try {
			byte[] data = Base64.getDecoder().decode(stored.substring(VERSION.length()));
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.DECRYPT_MODE, requireKey(), new GCMParameterSpec(TAG_BITS, data, 0, NONCE_BYTES));
			return new String(cipher.doFinal(data, NONCE_BYTES, data.length - NONCE_BYTES), StandardCharsets.UTF_8);
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException("Decryption failed (wrong key or tampered value)", e);
		}
	}

	private SecretKey requireKey() {
		if (key == null) {
			throw new IllegalStateException("DATA_ENCRYPTION_KEY is not configured");
		}
		return key;
	}
}
