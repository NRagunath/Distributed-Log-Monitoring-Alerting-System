package com.logmonitor.anomaly.controller;

import com.logmonitor.anomaly.ml.IsolationForestModel;
import com.logmonitor.anomaly.ml.ModelTrainer;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * REST endpoints for anomaly detection model management and status.
 */
@RestController
@RequestMapping("/api/v1/anomaly")
@RequiredArgsConstructor
public class AnomalyController {

    private final IsolationForestModel model;
    private final ModelTrainer modelTrainer;

    /**
     * Returns current model status: training timestamp and number of training
     * samples.
     * GET /api/v1/anomaly/status
     */
    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> status() {
        return ResponseEntity.ok(Map.of(
                "modelReady", model.isModelReady(),
                "trainedOnSamples", model.getTrainedOnSamples(),
                "trainedAt", model.getTrainedAt() != null ? model.getTrainedAt().toString() : "never",
                "service", "anomaly-detector"));
    }

    /**
     * Triggers an immediate model retraining outside the hourly schedule.
     * POST /api/v1/anomaly/retrain
     */
    @PostMapping("/retrain")
    public ResponseEntity<Map<String, String>> retrain() {
        modelTrainer.retrain();
        return ResponseEntity.ok(Map.of(
                "status", "RETRAINING_TRIGGERED",
                "message", "Model retraining initiated asynchronously."));
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        return ResponseEntity.ok(Map.of("status", "UP", "service", "anomaly-detector"));
    }
}
