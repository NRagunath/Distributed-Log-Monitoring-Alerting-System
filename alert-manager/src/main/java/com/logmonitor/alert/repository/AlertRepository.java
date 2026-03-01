package com.logmonitor.alert.repository;

import com.logmonitor.alert.entity.AlertEntity;
import com.logmonitor.common.enums.AlertSeverity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface AlertRepository extends JpaRepository<AlertEntity, String> {
    Page<AlertEntity> findByServiceId(String serviceId, Pageable pageable);

    Page<AlertEntity> findBySeverity(AlertSeverity severity, Pageable pageable);

    Page<AlertEntity> findByServiceIdAndSeverity(String serviceId, AlertSeverity severity, Pageable pageable);

    Page<AlertEntity> findByAcknowledgedFalse(Pageable pageable);
}
