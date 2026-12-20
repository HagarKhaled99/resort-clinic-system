package com.resortclinic.backend;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.TimeZone;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class BackendApplication {

	/** The resort's clock (Red Sea, Egypt). */
	static final String DEFAULT_ZONE = "Africa/Cairo";

	public static void main(String[] args) {
		// Feedback Dec 2026: "appointments appear in blank / unavailable periods". Render's servers run on UTC, so
		// every LocalDateTime.now() (visit times, "today", which slots are already over) was 2–3 hours behind the
		// resort: a 10:05 walk-in was saved at 08:05 – drawn in the closed hours before 09:00 and not blocking the
		// 10:00 slot. The whole app now runs on the resort's time zone (APP_TIME_ZONE, default Africa/Cairo).
		TimeZone.setDefault(TimeZone.getTimeZone(clinicZone(System.getenv("APP_TIME_ZONE"))));
		SpringApplication.run(BackendApplication.class, args);
	}

	/** The configured zone, or Africa/Cairo when it is empty or not a real zone id. */
	static ZoneId clinicZone(String configured) {
		if (configured == null || configured.isBlank()) return ZoneId.of(DEFAULT_ZONE);
		try {
			return ZoneId.of(configured.trim());
		} catch (DateTimeException e) {
			return ZoneId.of(DEFAULT_ZONE);
		}
	}

}
