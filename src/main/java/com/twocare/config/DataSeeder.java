package com.twocare.config;

import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import com.twocare.model.entity.PatientEntity;
import com.twocare.repository.PatientRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Seeds initial patient data on first startup.
 */
@Component
@Slf4j
public class DataSeeder implements CommandLineRunner {

	@Autowired
	private PatientRepository patientRepository;

	@Override
	public void run(String... args) {
		if (patientRepository.count() == 0) {
			patientRepository.save(PatientEntity.builder().id(UUID.randomUUID().toString()).name("Rahul Verma")
					.phone("+919876543210").preferredLanguage("hi").build());

			patientRepository.save(PatientEntity.builder().id(UUID.randomUUID().toString()).name("Anita Desai")
					.phone("+919876543211").preferredLanguage("en").build());

			patientRepository.save(PatientEntity.builder().id(UUID.randomUUID().toString()).name("Karthik Krishnan")
					.phone("+919876543212").preferredLanguage("ta").build());

			log.info("✅ Seeded initial patients into the database.");
		}

		log.info("═".repeat(60));
		log.info("  2Care.AI Voice Agent — Ready");
		log.info("═".repeat(60));
	}
}
