package com.miniGaj.com.files;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;

/**
 * File types the platform accepts, recognised by their first bytes ("magic
 * numbers"). The client's file name and Content-Type header are ignored: an .exe
 * renamed to .pdf is still not a PDF.
 */
public enum FileKind {

	PDF("application/pdf", "pdf"),
	JPEG("image/jpeg", "jpg"),
	PNG("image/png", "png"),
	WEBP("image/webp", "webp"),
	HEIC("image/heic", "heic"),
	MP4("video/mp4", "mp4"),
	MOV("video/quicktime", "mov");

	private final String mimeType;
	private final String extension;

	FileKind(String mimeType, String extension) {
		this.mimeType = mimeType;
		this.extension = extension;
	}

	public String mimeType() {
		return mimeType;
	}

	public String extension() {
		return extension;
	}

	public boolean isImage() {
		return mimeType.startsWith("image/");
	}

	public boolean isVideo() {
		return mimeType.startsWith("video/");
	}

	/** @param head at least the first 16 bytes of the file (fewer if the file is shorter) */
	public static Optional<FileKind> detect(byte[] head) {
		if (startsWith(head, 0, "%PDF-".getBytes(StandardCharsets.US_ASCII))) {
			return Optional.of(PDF);
		}
		if (startsWith(head, 0, new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF })) {
			return Optional.of(JPEG);
		}
		if (startsWith(head, 0, new byte[] { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A })) {
			return Optional.of(PNG);
		}
		if (startsWith(head, 0, ascii("RIFF")) && startsWith(head, 8, ascii("WEBP"))) {
			return Optional.of(WEBP);
		}
		if (startsWith(head, 4, ascii("ftyp"))) {
			String brand = head.length >= 12 ? new String(Arrays.copyOfRange(head, 8, 12), StandardCharsets.US_ASCII) : "";
			if (brand.startsWith("heic") || brand.startsWith("heix") || brand.startsWith("mif1")) {
				return Optional.of(HEIC);
			}
			if (brand.startsWith("qt")) {
				return Optional.of(MOV);
			}
			return Optional.of(MP4); // isom, mp41, mp42, avc1, M4V ...
		}
		return Optional.empty();
	}

	private static byte[] ascii(String value) {
		return value.getBytes(StandardCharsets.US_ASCII);
	}

	private static boolean startsWith(byte[] data, int offset, byte[] prefix) {
		if (data.length < offset + prefix.length) {
			return false;
		}
		for (int i = 0; i < prefix.length; i++) {
			if (data[offset + i] != prefix[i]) {
				return false;
			}
		}
		return true;
	}
}
