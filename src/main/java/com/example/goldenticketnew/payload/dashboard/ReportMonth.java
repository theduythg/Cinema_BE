package com.example.goldenticketnew.payload.dashboard;

import com.example.goldenticketnew.exception.BadRequestException;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;

public final class ReportMonth {
    private ReportMonth() {
    }

    public static YearMonth parse(String dateTime) {
        if (dateTime == null || dateTime.isBlank()) {
            throw new BadRequestException("Vui lòng nhập dateTime theo định dạng yyyy-MM hoặc yyyy-MM-dd.");
        }

        try {
            if (dateTime.matches("[0-9]{4}-[0-9]{2}")) {
                return YearMonth.parse(dateTime);
            }
            if (dateTime.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
                return YearMonth.from(LocalDate.parse(dateTime));
            }
        } catch (DateTimeParseException e) {
            throw new BadRequestException("Ngày báo cáo không hợp lệ.");
        }

        throw new BadRequestException("dateTime phải theo định dạng yyyy-MM hoặc yyyy-MM-dd.");
    }
}
