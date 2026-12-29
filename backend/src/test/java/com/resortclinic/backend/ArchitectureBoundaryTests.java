package com.resortclinic.backend;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import com.resortclinic.backend.exchange.HotelGuestDirectory.HotelGuest;

/**
 * The border between the hotel and the clinic (doctor's feedback Dec 2026), checked on the source code: a class that
 * crosses it fails the build. The only door is exchange.HotelGuestDirectory with a name, a room and a random reference.
 */
class ArchitectureBoundaryTests {

    private static final Path SOURCES = Path.of("src/main/java/com/resortclinic/backend");
    private static final List<String> HOTEL = List.of("hotel", "stay");
    private static final List<String> SHARED = List.of("exchange", "auth", "config", "health", "mail", "user", "validation");

    /** Hotel classes and tables a clinic package must never name. */
    private static final Pattern HOTEL_THINGS = Pattern.compile("backend\\.(hotel|stay)\\.|hotel\\.(guest_stays|employees)|\\bguest_stays\\b");
    private static final Pattern CLINIC_TABLES = Pattern.compile(
            "(?i)\\b(FROM|JOIN|INTO|UPDATE)\\s+(patients|patient_stays|encounters|follow_ups|emergency_alerts|prescriptions|intake_forms|medications)\\b");

    private static List<Path> javaFiles(Path folder) throws IOException {
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(f -> f.toString().endsWith(".java")).toList();
        }
    }

    private static List<String> packages() throws IOException {
        try (Stream<Path> dirs = Files.list(SOURCES)) {
            return dirs.filter(Files::isDirectory).map(d -> d.getFileName().toString()).toList();
        }
    }

    @Test
    void theClinicNeverReadsHotelClassesOrTables() throws IOException {
        List<String> crossings = new ArrayList<>();
        for (String pkg : packages()) {
            if (HOTEL.contains(pkg) || SHARED.contains(pkg)) continue;
            for (Path file : javaFiles(SOURCES.resolve(pkg))) {
                if (HOTEL_THINGS.matcher(Files.readString(file)).find()) crossings.add(SOURCES.relativize(file).toString());
            }
        }
        assertThat(crossings).as("clinic classes using hotel data").isEmpty();
    }

    @Test
    void theHotelNeverReadsClinicClassesOrTables() throws IOException {
        List<String> clinic = packages().stream().filter(p -> !HOTEL.contains(p) && !SHARED.contains(p)).toList();
        Pattern clinicClasses = Pattern.compile("backend\\.(" + String.join("|", clinic) + ")\\.");
        List<String> crossings = new ArrayList<>();
        for (String pkg : HOTEL) {
            for (Path file : javaFiles(SOURCES.resolve(pkg))) {
                String code = Files.readString(file);
                if (clinicClasses.matcher(code).find() || CLINIC_TABLES.matcher(code).find()) crossings.add(SOURCES.relativize(file).toString());
            }
        }
        assertThat(crossings).as("hotel classes using clinic data").isEmpty();
    }

    @Test
    void onlyTheNameAndTheRoomCrossTheBorder() {
        assertThat(Stream.of(HotelGuest.class.getRecordComponents()).map(c -> c.getName()))
                .containsExactly("reference", "name", "room");
    }
}
