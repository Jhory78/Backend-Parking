package com.parking.domain.entity;

import com.parking.domain.exception.FieldValidationException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * A day with the holiday rate (RF-38).
 */
@Entity
@Table(name = "holidays")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Holiday {

    @Id
    @Column(name = "holiday_date")
    private LocalDate date;

    @Column(nullable = false, length = 100)
    private String name;

    public static final int MAX_NAME_LENGTH = 100;

    /** RF-38. @throws FieldValidationException when the name is blank or too long. */
    public static Holiday of(LocalDate date, String name) {
        String trimmedName = name == null ? "" : name.strip();
        if (trimmedName.isEmpty() || trimmedName.length() > MAX_NAME_LENGTH) {
            throw new FieldValidationException("name",
                    "El nombre del festivo debe tener entre 1 y %d caracteres".formatted(MAX_NAME_LENGTH));
        }
        Holiday holiday = new Holiday();
        holiday.date = date;
        holiday.name = trimmedName;
        return holiday;
    }
}
