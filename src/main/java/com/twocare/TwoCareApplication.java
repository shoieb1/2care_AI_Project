package com.twocare;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 2Care.AI — Voice Health Assistant
 * Real-Time Multilingual Voice AI Agent for Clinical Appointment Booking.
 * Built with Spring Boot, MySQL, and Groq LLM.
 */
@SpringBootApplication
@EnableAsync
@EnableScheduling
public class TwoCareApplication {

    public static void main(String[] args) {
        SpringApplication.run(TwoCareApplication.class, args);
    }
}
