package com.logmonitor.anomaly.config;

import com.logmonitor.anomaly.ml.IsolationForestModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ModelConfig {
    /**
     * Singleton model bean shared between ModelTrainer and
     * AnomalyDetectionConsumer.
     */
    @Bean
    public IsolationForestModel isolationForestModel() {
        return new IsolationForestModel();
    }
}
