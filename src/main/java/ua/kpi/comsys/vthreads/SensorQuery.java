package ua.kpi.comsys.vthreads;

/** Запит до телеметрії: який пристрій і яку метрику потрібно отримати. */
public record SensorQuery(String deviceId, String metricType) {
}
