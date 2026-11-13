package com.miniGaj.com.party;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(PartyProperties.class)
public class PartyConfig {
}
