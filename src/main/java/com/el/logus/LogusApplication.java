package com.el.logus;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class LogusApplication {

	public static void main(String[] args) {
		SpringApplication.run(LogusApplication.class, args);
	}

}
