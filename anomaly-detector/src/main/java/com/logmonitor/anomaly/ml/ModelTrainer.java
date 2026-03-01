package com.logmonitor.anomaly.ml;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.logmonitor.anomaly.repository.LogFeatureRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Periodic model trainer using @Scheduled.
 * Fetches recent log feature vectors from MySQL, normalizes them,
 * and retrains the IsolationForestModel once per hour.
 *
 * The active model is updated atomically — inference continues uninterrupted.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ModelTrainer {

    private final IsolationForestModel model;
    private final LogFeatureRepository featureRepository;
    private final ObjectMapper objectMapper;

    @Value("${anomaly.training.lookback-hours:48}")
    private int lookbackHours;

    @Value("${anomaly.model.save-path:/tmp/isolation-forest.model}")
    private String modelSavePath;

    @PostConstruct
    public void initializeModel() {
        // Try to load a previously saved model for immediate inference capability
        try {
            model.load(Paths.get(modelSavePath));
        } catch (Exception e) {
            log.info("No saved model found or load failed. Will train from scratch on first cycle.");
        }
        // Trigger an initial training pass
        retrain();
    }

    /**
     * Scheduled hourly retraining.
     * Fetches last N hours of feature vectors, normalizes, and retrains.
     */
    @Scheduled(cron = "${anomaly.training.cron:0 0 * * * *}") // Every hour at :00
    public void retrain() {
        log.info("Starting scheduled IsolationForest retraining...");
        try {
            LocalDateTime since = LocalDateTime.now().minusHours(lookbackHours);
            List<String> featureJsons = featureRepository.findFeatureVectorsSince(since);

            if (featureJsons.isEmpty()) {
                log.warn("No feature vectors found for retraining. Skipping.");
                return;
            }

            double[][] matrix = buildMatrix(featureJsons);
            double[][] normalized = zScoreNormalize(matrix);
            model.train(normalized);

            // Persist model for restart recovery
            try {
                model.save(Paths.get(modelSavePath));
            } catch (IOException e) {
                log.warn("Could not save model to disk: {}", e.getMessage());
            }

        } catch (Exception e) {
            log.error("Retraining failed: {}", e.getMessage(), e);
        }
    }

    private double[][] buildMatrix(List<String> featureJsons) {
        return featureJsons.stream()
                .map(json -> {
                    try {
                        return objectMapper.readValue(json, double[].class);
                    } catch (Exception e) {
                        return null;
                    }
                })
                .filter(v -> v != null && v.length > 0)
                .toArray(double[][]::new);
    }

    /**
     * Z-score normalization per column: (x - mean) / stddev.
     * Makes feature scales comparable across dimensions.
     */
    private double[][] zScoreNormalize(double[][] matrix) {
        if (matrix.length == 0)
            return matrix;
        int rows = matrix.length;
        int cols = matrix[0].length;
        double[] mean = new double[cols];
        double[] std = new double[cols];

        // Compute column means
        for (double[] row : matrix)
            for (int j = 0; j < cols; j++)
                mean[j] += row[j];
        for (int j = 0; j < cols; j++)
            mean[j] /= rows;

        // Compute column std devs
        for (double[] row : matrix)
            for (int j = 0; j < cols; j++)
                std[j] += Math.pow(row[j] - mean[j], 2);
        for (int j = 0; j < cols; j++)
            std[j] = Math.sqrt(std[j] / rows + 1e-8); // epsilon avoids div-by-zero

        // Apply normalization
        double[][] normalized = new double[rows][cols];
        for (int i = 0; i < rows; i++)
            for (int j = 0; j < cols; j++)
                normalized[i][j] = (matrix[i][j] - mean[j]) / std[j];

        return normalized;
    }
}
