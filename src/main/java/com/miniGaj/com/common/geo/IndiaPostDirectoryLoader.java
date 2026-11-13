package com.miniGaj.com.common.geo;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HexFormat;
import java.util.zip.GZIPInputStream;

import javax.sql.DataSource;

import org.postgresql.PGConnection;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Loads the bundled India Post directory into {@code india_post_offices} when the
 * table holds an older version (or nothing). The file's hash is its version, so
 * replacing the file is all an update takes. Runs once per new file, not per start.
 */
@Slf4j
@Component
@Order(0)
@RequiredArgsConstructor
class IndiaPostDirectoryLoader implements ApplicationRunner {

	static final String RESOURCE = "geo/india-post-offices.csv.gz";
	private static final String DATASET = "india_post_offices";

	private final DataSource dataSource;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transactions;
	private final IndiaLocations locations;

	@Override
	public void run(ApplicationArguments args) throws Exception {
		ClassPathResource resource = new ClassPathResource(RESOURCE);
		String version = sha256(resource);
		if (version.equals(loadedVersion())) {
			return;
		}
		transactions.executeWithoutResult(status -> {
			// Several instances may start together: one loads, the others see it done.
			jdbc.execute("SELECT pg_advisory_xact_lock(hashtext('" + DATASET + "'))");
			if (version.equals(loadedVersion())) {
				return;
			}
			long started = System.currentTimeMillis();
			jdbc.execute("TRUNCATE india_post_offices RESTART IDENTITY");
			long rows = copy(resource);
			jdbc.update("""
					INSERT INTO geo_datasets (name, version, row_count, loaded_at) VALUES (?, ?, ?, now())
					ON CONFLICT (name) DO UPDATE SET version = EXCLUDED.version, row_count = EXCLUDED.row_count,
					loaded_at = EXCLUDED.loaded_at""", DATASET, version, rows);
			log.info("Loaded {} India Post offices ({}) in {} ms", rows, version.substring(0, 12),
					System.currentTimeMillis() - started);
		});
		locations.evictCaches();
	}

	private String loadedVersion() {
		return jdbc.query("SELECT version FROM geo_datasets WHERE name = ?", rs -> rs.next() ? rs.getString(1) : null,
				DATASET);
	}

	/** COPY on the transaction's own connection, so the load commits or rolls back as one. */
	private long copy(ClassPathResource resource) {
		Connection connection = DataSourceUtils.getConnection(dataSource);
		try (Reader reader = new InputStreamReader(new GZIPInputStream(resource.getInputStream()), StandardCharsets.UTF_8)) {
			return connection.unwrap(PGConnection.class).getCopyAPI().copyIn("""
					COPY india_post_offices (pincode, office_name, office_type, delivery, district, state, latitude, longitude)
					FROM STDIN WITH (FORMAT csv, HEADER true)""", reader);
		} catch (SQLException | IOException e) {
			throw new IllegalStateException("Could not load " + RESOURCE, e);
		} finally {
			DataSourceUtils.releaseConnection(connection, dataSource);
		}
	}

	private static String sha256(ClassPathResource resource) throws IOException {
		try (InputStream in = resource.getInputStream()) {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			byte[] buffer = new byte[64 * 1024];
			for (int n; (n = in.read(buffer)) > 0;) {
				digest.update(buffer, 0, n);
			}
			return HexFormat.of().formatHex(digest.digest());
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
