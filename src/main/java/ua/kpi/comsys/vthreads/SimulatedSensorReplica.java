package ua.kpi.comsys.vthreads;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Імітація репліки: блокуюча затримка {@code Thread.sleep} у заданому діапазоні та випадкове
 * значення метрики в допустимих межах для її типу.
 */
public final class SimulatedSensorReplica implements SensorReplica {

    public static final int DEFAULT_MIN_DELAY_MS = 100;
    public static final int DEFAULT_MAX_DELAY_MS = 600;

    private final String name;
    private final int minDelayMs;
    private final int maxDelayMs;

    public SimulatedSensorReplica(String name, int minDelayMs, int maxDelayMs) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name cannot be null or blank");
        }
        if (minDelayMs < 0 || maxDelayMs < minDelayMs) {
            throw new IllegalArgumentException("delay range must satisfy 0 <= min <= max");
        }
        this.name = name;
        this.minDelayMs = minDelayMs;
        this.maxDelayMs = maxDelayMs;
    }

    /** Replica-A, Replica-B, Replica-C із затримкою 100-600 мс (за специфікацією). */
    public static List<SensorReplica> defaultReplicas() {
        return replicas(DEFAULT_MIN_DELAY_MS, DEFAULT_MAX_DELAY_MS);
    }

    public static List<SensorReplica> replicas(int minDelayMs, int maxDelayMs) {
        return List.of(
                new SimulatedSensorReplica("Replica-A", minDelayMs, maxDelayMs),
                new SimulatedSensorReplica("Replica-B", minDelayMs, maxDelayMs),
                new SimulatedSensorReplica("Replica-C", minDelayMs, maxDelayMs));
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public SensorPing fetch(SensorQuery query) throws InterruptedException {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Thread.sleep(random.nextLong(minDelayMs, maxDelayMs + 1L));
        return new SensorPing(query.deviceId(), name, randomValue(query.metricType(), random), Instant.now());
    }

    private static double randomValue(String metricType, ThreadLocalRandom random) {
        return switch (metricType) {
            case "TEMPERATURE" -> random.nextDouble(-40.0, 85.0);
            case "HUMIDITY" -> random.nextDouble(0.0, 100.0);
            case "PRESSURE" -> random.nextDouble(900.0, 1100.0);
            case "VOLTAGE" -> random.nextDouble(3.0, 24.0);
            default -> throw new IllegalArgumentException("Unknown metricType: " + metricType);
        };
    }
}
