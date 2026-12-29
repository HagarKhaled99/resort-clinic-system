package com.resortclinic.backend.config;

import java.time.temporal.Temporal;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import jakarta.validation.ConstraintViolation;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.InvalidFormatException;

/**
 * Wrong input: always 400 with a sentence the person at the form understands ("Temperature must be at most 44."), instead
 * of "Validation failed for object='createRequest'. Error count: 1". What was typed is never repeated in the answer.
 */
@RestControllerAdvice
public class InputErrorAdvice {

    static final String UNREADABLE = "The data could not be read. Check the form and try again.";
    private static final int MOST = 3; // the first problems are enough to go on

    private static final Map<String, String> LABELS = Map.of(
            "systolic", "Upper blood pressure", "diastolic", "Lower blood pressure", "spo2", "Oxygen saturation",
            "spo2Scale", "Oxygen scale", "dob", "Date of birth", "durationDays", "Number of days",
            "gestationWeeks", "Pregnancy week", "minQuantity", "Minimum stock");

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> invalid(MethodArgumentNotValidException e) {
        List<String> problems = e.getAllErrors().stream().map(InputErrorAdvice::sentence).distinct().sorted().limit(MOST).toList();
        return badRequest(String.join(" ", problems));
    }

    /** A date like 2026-02-30, a word where a number belongs, or no JSON at all. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> unreadable(HttpMessageNotReadableException e) {
        if (!(e.getCause() instanceof JacksonException problem)) return badRequest(UNREADABLE);
        String field = problem.getPath().stream().map(JacksonException.Reference::getPropertyName)
                .filter(java.util.Objects::nonNull).reduce((first, last) -> last).orElse(null);
        if (field == null) return badRequest(UNREADABLE);
        Class<?> wanted = problem instanceof InvalidFormatException format ? format.getTargetType() : null;
        return badRequest(label(field) + " " + expected(wanted) + ".");
    }

    /** ?month=2026-13 or /patients/abc */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, Object>> wrongParameter(MethodArgumentTypeMismatchException e) {
        return badRequest(label(e.getName()) + " " + expected(e.getRequiredType()) + ".");
    }

    private static String sentence(ObjectError error) {
        ConstraintViolation<?> broken = error.unwrap(ConstraintViolation.class);
        String own = broken.getMessageTemplate();
        if (!own.startsWith("{")) return own.matches(".*[.!?]$") ? own : own + "."; // written for this form
        String field = error instanceof FieldError f ? f.getField() : "";
        return label(field) + " " + rule(broken) + ".";
    }

    /** The standard rules in our own words: the library's texts change with the language of the browser. */
    private static String rule(ConstraintViolation<?> broken) {
        Map<String, Object> limits = broken.getConstraintDescriptor().getAttributes();
        return switch (broken.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName()) {
            case "NotNull", "NotBlank", "NotEmpty" -> "is missing";
            case "Size" -> size(broken.getInvalidValue(), (int) limits.get("min"), (int) limits.get("max"));
            case "Min", "DecimalMin" -> "must be at least " + limits.get("value");
            case "Max", "DecimalMax" -> "must be at most " + limits.get("value");
            case "PositiveOrZero" -> "cannot be negative";
            default -> "is not valid";
        };
    }

    private static String size(Object value, int min, int max) {
        boolean list = value instanceof Collection<?>;
        int length = list ? ((Collection<?>) value).size() : value.toString().length();
        return length < min ? "is too short" : list ? "has too many entries (at most " + max + ")" : "is too long (at most " + max + " characters)";
    }

    private static String expected(Class<?> wanted) {
        if (wanted == null) return "is not valid";
        if (java.time.LocalDate.class.equals(wanted)) return "is not a real date";
        if (Temporal.class.isAssignableFrom(wanted)) return "is not a real date or time";
        if (Number.class.isAssignableFrom(wanted) || wanted.isPrimitive() && wanted != boolean.class) return "must be a number";
        return wanted.isEnum() ? "is not one of the possible choices" : "is not valid";
    }

    /** "vitalSigns.temperature" -> "Temperature", "prescriptions[0].dose" -> "Dose", "fullName" -> "Full name". */
    static String label(String path) {
        String field = path.substring(path.lastIndexOf('.') + 1).replaceAll("\\[.*", "");
        if (LABELS.containsKey(field)) return LABELS.get(field);
        String words = field.replaceAll("([a-z])([A-Z])", "$1 $2").toLowerCase(java.util.Locale.ROOT);
        return words.isEmpty() ? "The form" : Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    private static ResponseEntity<Map<String, Object>> badRequest(String message) {
        return ResponseEntity.badRequest().body(Map.of("status", 400, "error", "Bad Request", "message", message));
    }
}
