package com.miniGaj.com.iam.security;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.miniGaj.com.iam.support.TestProperties;

class EndpointAuthorizationVerifierTest {

	@SuppressWarnings("unused")
	static class Handlers {
		@RequirePermission("REPORT_VIEW")
		public void protectedEndpoint() {
		}

		public void unprotectedEndpoint() {
		}

		@RequirePermission("REPORT_VIEW")
		void packagePrivateEndpoint() {
		}
	}

	@Test
	void acceptsAnnotatedPublicEndpointsAndIgnoresAuthAndLegacyPaths() throws Exception {
		EndpointAuthorizationVerifier verifier = verifierFor(Map.of(
				"/api/v1/reports", "protectedEndpoint",
				"/api/v1/auth/me", "unprotectedEndpoint",
				"/plot/v1/legacy", "unprotectedEndpoint"));
		assertThatCode(verifier::verify).doesNotThrowAnyException();
	}

	@Test
	void rejectsEndpointWithoutARule() throws Exception {
		assertThatThrownBy(verifierFor(Map.of("/api/v1/leads", "unprotectedEndpoint"))::verify)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("no rule");
	}

	@Test
	void rejectsNonPublicEndpointBecauseTheRuleWouldBeIgnored() throws Exception {
		assertThatThrownBy(verifierFor(Map.of("/api/v1/leads", "packagePrivateEndpoint"))::verify)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("not public");
	}

	private static EndpointAuthorizationVerifier verifierFor(Map<String, String> pathToMethod) throws Exception {
		Handlers bean = new Handlers();
		Map<RequestMappingInfo, HandlerMethod> methods = new java.util.HashMap<>();
		for (Map.Entry<String, String> e : pathToMethod.entrySet()) {
			methods.put(RequestMappingInfo.paths(e.getKey()).build(),
					new HandlerMethod(bean, Handlers.class.getDeclaredMethod(e.getValue())));
		}
		RequestMappingHandlerMapping mapping = mock(RequestMappingHandlerMapping.class);
		when(mapping.getHandlerMethods()).thenReturn(methods);
		return new EndpointAuthorizationVerifier(mapping, TestProperties.defaults());
	}
}
