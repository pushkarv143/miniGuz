package com.miniGaj.com.iam.service;

/** Coarse browser / OS labels for the session list ("Chrome - Windows"). Display only. */
final class UserAgentParser {

	private UserAgentParser() {
	}

	static String browser(String userAgent) {
		if (userAgent == null) return null;
		if (userAgent.contains("Edg/")) return "Edge";
		if (userAgent.contains("OPR/") || userAgent.contains("Opera")) return "Opera";
		if (userAgent.contains("Firefox/")) return "Firefox";
		if (userAgent.contains("Chrome/")) return "Chrome";
		if (userAgent.contains("Safari/")) return "Safari";
		if (userAgent.contains("PostmanRuntime")) return "Postman";
		if (userAgent.startsWith("curl/")) return "curl";
		return "Other";
	}

	static String operatingSystem(String userAgent) {
		if (userAgent == null) return null;
		if (userAgent.contains("Windows")) return "Windows";
		if (userAgent.contains("Android")) return "Android";
		if (userAgent.contains("iPhone") || userAgent.contains("iPad")) return "iOS";
		if (userAgent.contains("Mac OS X")) return "macOS";
		if (userAgent.contains("Linux")) return "Linux";
		return "Other";
	}
}
