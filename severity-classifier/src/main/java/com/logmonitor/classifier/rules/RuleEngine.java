package com.logmonitor.classifier.rules;

import com.logmonitor.common.dto.AlertEvent;
import com.logmonitor.common.dto.LogEntry;
import com.logmonitor.common.enums.AlertSeverity;
import com.logmonitor.common.enums.AlertType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Chain-of-responsibility rule engine.
 * Evaluates all registered rules ordered by priority and collects matching
 * alerts.
 * Multiple rules can fire on a single log entry.
 */
@Slf4j
@Component
public class RuleEngine {

    private final List<ClassificationRule> rules;

    public RuleEngine(List<ClassificationRule> rules) {
        // Sort by priority ascending (lower number = evaluated first)
        this.rules = rules.stream()
                .sorted((a, b) -> Integer.compare(a.priority(), b.priority()))
                .collect(Collectors.toList());
        log.info("RuleEngine initialized with {} rules: {}",
                rules.size(),
                rules.stream().map(r -> r.getClass().getSimpleName()).collect(Collectors.joining(", ")));
    }

    /**
     * Evaluates all rules against the given log entry.
     *
     * @param entry the parsed log entry to evaluate
     * @return list of AlertEvent objects from all matching rules (may be empty)
     */
    public List<AlertEvent> evaluate(LogEntry entry) {
        return rules.stream()
                .filter(rule -> {
                    try {
                        return rule.matches(entry);
                    } catch (Exception e) {
                        log.warn("Rule [{}] threw exception for entry [{}]: {}",
                                rule.getClass().getSimpleName(), entry.getId(), e.getMessage());
                        return false;
                    }
                })
                .map(rule -> {
                    try {
                        return Optional.of(rule.buildAlert(entry));
                    } catch (Exception e) {
                        log.error("Rule [{}] failed to build alert for entry [{}]: {}",
                                rule.getClass().getSimpleName(), entry.getId(), e.getMessage());
                        return Optional.<AlertEvent>empty();
                    }
                })
                .filter(Optional::isPresent)
                .map(Optional::get)
                .collect(Collectors.toList());
    }
}
