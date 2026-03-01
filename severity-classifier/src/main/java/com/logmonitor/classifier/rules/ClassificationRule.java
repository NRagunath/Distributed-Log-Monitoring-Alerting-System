package com.logmonitor.classifier.rules;

import com.logmonitor.common.dto.AlertEvent;
import com.logmonitor.common.dto.LogEntry;

/**
 * Interface for a single classification rule.
 * Rules are evaluated in chain-of-responsibility order by the RuleEngine.
 */
public interface ClassificationRule {

    /**
     * Returns true if this rule applies to the given log entry.
     */
    boolean matches(LogEntry entry);

    /**
     * Builds the alert event for this rule given a matching log entry.
     * Called only when {@link #matches(LogEntry)} returns true.
     */
    AlertEvent buildAlert(LogEntry entry);

    /**
     * Priority order — lower value = evaluated first.
     */
    default int priority() {
        return 100;
    }
}
