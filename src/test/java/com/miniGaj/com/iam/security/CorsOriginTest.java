package com.miniGaj.com.iam.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class CorsOriginTest {

	@Test
	void frontendUrlsAreReducedToTheirOrigin() {
		assertThat(SecurityConfig.originOf("http://localhost:3000/admin")).isEqualTo("http://localhost:3000");
		assertThat(SecurityConfig.originOf("https://app.example.com/")).isEqualTo("https://app.example.com");
		assertThat(SecurityConfig.originOf("https://admin.example.com:8443/portal/x")).isEqualTo("https://admin.example.com:8443");
	}

	@Test
	void relativeOrMalformedUrlsFailFast() {
		assertThatThrownBy(() -> SecurityConfig.originOf("/admin")).isInstanceOf(IllegalStateException.class);
	}
}
