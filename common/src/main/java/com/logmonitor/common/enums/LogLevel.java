package com.logmonitor.common.enums;

/**
 * Log severity levels ordered from least to most severe.
 * Used for classification, filtering, and alert thresholding.
 */
public enum LogLevel {
    TRACE(0),
    DEBUG(1),
    INFO(2),
    WARN(3),
    ERROR(4),
    FATAL(5);

    private final int ordinalValue;

    LogLevel(int ordinalValue) {
        this.ordinalValue = ordinalValue;
    }

    public int getOrdinalValue() {
        return ordinalValue;
    }

    public boolean isAtLeast(LogLevel other) {
        return this.ordinalValue >= other.ordinalValue;
    }

    public static LogLevel fromString(String level) {
        if (level == null) return INFO;
        try {
            return LogLevel.valueOf(level.toUpperCase().trim());
        } catch (IllegalArgumentException e) {
            return INFO;
        }
    }
}
