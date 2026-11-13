package com.miniGaj.com.iam.config;

import java.time.Clock;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@EnableConfigurationProperties({ IamProperties.class, PhoneAuthProperties.class })
public class IamConfig {

	/** Injected wherever "now" matters, so tests can control time. */
	@Bean
	public Clock clock() {
		return Clock.systemUTC();
	}
}
