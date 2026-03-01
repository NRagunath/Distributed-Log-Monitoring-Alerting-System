package com.logmonitor.anomaly.ml;

import lombok.extern.slf4j.Slf4j;
import smile.anomaly.IsolationForest;

import java.io.*;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Wrapper around Smile ML's IsolationForest.
 * Thread-safe via AtomicReference for lock-free model swapping during
 * retraining.
 *
 * Anomaly scores range from 0 to 1:
 * - Score close to 1 → anomalous (isolated quickly in the forest)
 * - Score close to 0 → normal (requires many partitions to isolate)
 */
@Slf4j
public class IsolationForestModel implements Serializable {

    private static final long serialVersionUID = 1L;

    private static final int NUM_TREES = 100;
    private static final int SUBSAMPLE_SIZE = 256;

    private final AtomicReference<IsolationForest> modelRef = new AtomicReference<>();
    private volatile int trainedOnSamples = 0;
    private volatile java.time.LocalDateTime trainedAt;

    /**
     * Trains a new Isolation Forest model on the provided feature matrix.
     * Atomically replaces the active model after training completes.
     *
     * @param featureMatrix rows = log samples, cols = feature dimensions
     */
    public void train(double[][] featureMatrix) {
        if (featureMatrix == null || featureMatrix.length < 10) {
            log.warn("Insufficient training data ({}samples). Skipping retraining.",
                    featureMatrix == null ? 0 : featureMatrix.length);
            return;
        }

        log.info("Training IsolationForest on {} samples with {} trees, subsample={}",
                featureMatrix.length, NUM_TREES, SUBSAMPLE_SIZE);

        try {
            IsolationForest newModel = IsolationForest.fit(featureMatrix, NUM_TREES, SUBSAMPLE_SIZE);
            modelRef.set(newModel);
            trainedOnSamples = featureMatrix.length;
            trainedAt = java.time.LocalDateTime.now();
            log.info("IsolationForest training complete. Samples={}, trainedAt={}", trainedOnSamples, trainedAt);
        } catch (Exception e) {
            log.error("IsolationForest training failed: {}", e.getMessage(), e);
        }
    }

    /**
     * Scores a single feature vector for anomaly likelihood.
     *
     * @param featureVector the normalized feature vector
     * @return anomaly score in [0,1]; higher = more anomalous. Returns 0 if model
     *         not trained yet.
     */
    public double score(double[] featureVector) {
        IsolationForest model = modelRef.get();
        if (model == null) {
            log.debug("Model not yet trained — returning safe score 0.0");
            return 0.0;
        }
        try {
            return model.score(featureVector);
        } catch (Exception e) {
            log.warn("Scoring failed for feature vector: {}", e.getMessage());
            return 0.0;
        }
    }

    public boolean isModelReady() {
        return modelRef.get() != null;
    }

    public int getTrainedOnSamples() {
        return trainedOnSamples;
    }

    public java.time.LocalDateTime getTrainedAt() {
        return trainedAt;
    }

    /**
     * Serializes the current model to disk for persistence across restarts.
     */
    public void save(Path path) throws IOException {
        IsolationForest model = modelRef.get();
        if (model == null) {
            log.warn("No model to save.");
            return;
        }
        try (ObjectOutputStream oos = new ObjectOutputStream(new FileOutputStream(path.toFile()))) {
            oos.writeObject(model);
            log.info("Model saved to {}", path);
        }
    }

    /**
     * Loads a previously serialized model from disk.
     */
    public void load(Path path) throws IOException, ClassNotFoundException {
        if (!path.toFile().exists()) {
            log.info("No saved model found at {}. Starting fresh.", path);
            return;
        }
        try (ObjectInputStream ois = new ObjectInputStream(new FileInputStream(path.toFile()))) {
            IsolationForest loaded = (IsolationForest) ois.readObject();
            modelRef.set(loaded);
            log.info("Model loaded from {}", path);
        }
    }
}
