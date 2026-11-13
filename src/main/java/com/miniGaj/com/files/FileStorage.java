package com.miniGaj.com.files;

import java.io.IOException;
import java.io.InputStream;

/**
 * Where file bytes live. {@link LocalFileStorage} keeps them in a private directory;
 * an S3 / MinIO / Azure Blob implementation is one more bean of this interface
 * (keys are already "yyyy/MM/uuid", object-store friendly).
 */
public interface FileStorage {

	void put(String key, InputStream content, long size, String contentType) throws IOException;

	InputStream open(String key) throws IOException;

	void delete(String key) throws IOException;
}
