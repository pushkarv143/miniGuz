package com.miniGaj.com.common.db;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Next value of a Postgres sequence, qualified with the application's schema so it
 * works whatever the connection's search_path is. Used for human-readable numbers
 * (agent codes, plot codes, booking numbers...) that must never repeat - unlike
 * time-based ids, a sequence cannot collide across nodes or restarts.
 */
@Component
public class Sequences {

	private final JdbcTemplate jdbc;
	private final String schemaPrefix;

	public Sequences(JdbcTemplate jdbc,
			@Value("${spring.jpa.properties.hibernate.default_schema:}") String schema) {
		this.jdbc = jdbc;
		this.schemaPrefix = schema == null || schema.isBlank() ? "" : schema.trim() + ".";
	}

	/** @param sequence unqualified name, e.g. {@code agent_code_seq} (letters, digits, underscore only) */
	public long next(String sequence) {
		if (!sequence.matches("^[a-z_][a-z0-9_]*$")) {
			throw new IllegalArgumentException("Invalid sequence name: " + sequence);
		}
		Long value = jdbc.queryForObject("select nextval(?::regclass)", Long.class, schemaPrefix + sequence);
		return value == null ? 0 : value;
	}
}
