package com.parking.infrastructure.adapter.in.rest.export;

import com.parking.domain.exception.FieldValidationException;
import org.springframework.http.MediaType;

import java.util.Arrays;
import java.util.Locale;

/** File formats a report is exported to (RF-51, RF-52). */
public enum ExportFormat {

    PDF("pdf", MediaType.APPLICATION_PDF),
    XLSX("xlsx", MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));

    public static final String FIELD = "format";

    private final String extension;
    private final MediaType mediaType;

    ExportFormat(String extension, MediaType mediaType) {
        this.extension = extension;
        this.mediaType = mediaType;
    }

    public String extension() {
        return extension;
    }

    public MediaType mediaType() {
        return mediaType;
    }

    /** {@code pdf} or {@code xlsx}, any case. */
    public static ExportFormat parse(String raw) {
        String value = raw == null ? "" : raw.strip().toLowerCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(format -> format.extension.equals(value))
                .findFirst()
                .orElseThrow(() -> new FieldValidationException(FIELD, "El formato debe ser pdf o xlsx"));
    }
}
