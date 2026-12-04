package ua.kpi.comsys.vthreads;

import java.time.Instant;

/** Відповідь однієї репліки: значення метрики та вузол, який його повернув. */
public record SensorPing(String deviceId, String replicaNode, double metricValue, Instant timestamp) {
}
