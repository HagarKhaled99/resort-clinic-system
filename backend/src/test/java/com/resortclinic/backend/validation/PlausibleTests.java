package com.resortclinic.backend.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The limits themselves, on a fixed day: 29 December 2026. */
class PlausibleTests {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 29);

    @ParameterizedTest
    @ValueSource(strings = {"1700-05-01", "1799-12-31", "1850-01-01", "0026-03-14", "0001-01-01", "1905-12-29"})
    void nobodyIsOlderThan120(String born) {
        assertThat(Plausible.birthDateProblem(LocalDate.parse(born), TODAY)).contains("nobody is older than 120 years");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-12-30", "2027-01-01", "2126-05-01", "9999-12-31"})
    void nobodyIsBornInTheFuture(String born) {
        assertThat(Plausible.birthDateProblem(LocalDate.parse(born), TODAY)).contains("cannot be in the future");
    }

    /** Born today, a leap day, and the last day on which somebody is still 120. */
    @ParameterizedTest
    @ValueSource(strings = {"2026-12-29", "2024-02-29", "1990-05-04", "1926-12-29", "1905-12-30"})
    void everyAgeFrom0To120IsAccepted(String born) {
        assertThat(Plausible.birthDateProblem(LocalDate.parse(born), TODAY)).isNull();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "2026-12-20, 2026-12-10, 1990-01-01, departure date cannot be before the arrival",
            "1989-12-20, 2026-12-30, 1990-01-01, arrival date cannot be before the date of birth",
            "1700-12-20, 2026-12-30, -,          check the arrival date",
            "2126-12-20, 2126-12-30, -,          check the arrival date",
            "-,          2199-01-01, -,          check the departure date",
            "-,          1700-01-01, -,          check the departure date",
            "2026-12-20, 2028-01-05, 1990-01-01, not longer than one year"})
    void aStayThatCannotBeTrue(LocalDate arrival, LocalDate departure, LocalDate born, String problem) {
        assertThat(Plausible.stayProblem(arrival, departure, born, TODAY)).contains(problem);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "2026-12-20, 2026-12-20, 1990-01-01", // leaves on the day of arrival
            "2026-12-20, 2027-12-20, 1990-01-01", // exactly one year
            "2026-12-29, 2027-01-05, 2026-12-29", // born on the day of arrival
            "2023-06-01, 2023-06-10, 1990-01-01", // an old record that is corrected later
            "-, -, -", "2026-12-20, -, 1990-01-01", "-, 2027-01-05, 1990-01-01"})
    void aNormalStay(LocalDate arrival, LocalDate departure, LocalDate born) {
        assertThat(Plausible.stayProblem(arrival, departure, born, TODAY)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Anna-Maria O'Neil", "محمد علي", "Иван Петров", "Łukasz Żak", "José Núñez Jr.", "Ng"})
    void namesOfEveryAlphabet(String name) {
        assertThat(name).matches(Plausible.NAME);
    }

    @ParameterizedTest
    @ValueSource(strings = {"12345", "Anna2", "???", "---", ".", "٣٤٥"})
    void notAName(String name) {
        assertThat(name).doesNotMatch(Plausible.NAME);
    }

    @Test
    void passportNumbers() {
        assertThat("C01X00T47").matches(Plausible.PASSPORT);
        assertThat("PL 88-01 234").matches(Plausible.PASSPORT);
        assertThat("-----").doesNotMatch(Plausible.PASSPORT);
        assertThat("A   1").doesNotMatch(Plausible.PASSPORT);
        assertThat("1234").doesNotMatch(Plausible.PASSPORT);
    }

    @Test
    void eMailAddresses() {
        assertThat("ola.nowak@mail.example.com").matches(Plausible.EMAIL);
        assertThat("").as("e-mail is optional").matches(Plausible.EMAIL);
        for (String wrong : new String[] {"ola", "ola@example", "@example.com", "ola@@example.com", "ola@example."}) {
            assertThat(wrong).doesNotMatch(Plausible.EMAIL);
        }
    }
}
