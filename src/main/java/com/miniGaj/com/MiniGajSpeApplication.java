package com.miniGaj.com;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
public class MiniGajSpeApplication {

	public static void main(String[] args) {
		SpringApplication.run(MiniGajSpeApplication.class, args);
	}

}
