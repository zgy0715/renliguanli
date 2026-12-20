package com.hrms.common;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;

public final class Months {
    private Months() {}

    public static YearMonth parse(String month) {
        if (month == null || !month.matches("[0-9]{4}-[0-9]{2}")) {
            throw new BizException("月份格式应为 YYYY-MM");
        }
        try {
            return YearMonth.parse(month);
        } catch (DateTimeParseException e) {
            throw new BizException("月份无效");
        }
    }
}
