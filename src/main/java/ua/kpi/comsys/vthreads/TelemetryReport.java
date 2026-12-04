package ua.kpi.comsys.vthreads;

/** Підсумок опитування: найшвидша відповідь та повний час очікування. */
public record TelemetryReport(String traceId, SensorQuery query, SensorPing fastestPing, long totalLatencyMs) {
}
