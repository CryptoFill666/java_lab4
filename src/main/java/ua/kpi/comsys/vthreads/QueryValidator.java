package ua.kpi.comsys.vthreads;

import java.util.Set;
import java.util.regex.Pattern;

/** Сувора валідація {@link SensorQuery}: однакова для всіх трьох реалізацій. */
final class QueryValidator {

    static final Pattern DEVICE_ID = Pattern.compile("DEV-[A-Z0-9]{4,8}");
    static final Set<String> METRIC_TYPES = Set.of("TEMPERATURE", "HUMIDITY", "PRESSURE", "VOLTAGE");

    private QueryValidator() {
    }

    static void validate(SensorQuery query) {
        if (query == null) {
            throw new IllegalArgumentException("query cannot be null");
        }
        String deviceId = query.deviceId();
        if (deviceId == null || !DEVICE_ID.matcher(deviceId).matches()) {
            throw new IllegalArgumentException(
                    "deviceId must match " + DEVICE_ID.pattern() + ", but was: " + deviceId);
        }
        String metricType = query.metricType();
        if (metricType == null || !METRIC_TYPES.contains(metricType)) {
            throw new IllegalArgumentException(
                    "metricType must be one of " + METRIC_TYPES + ", but was: " + metricType);
        }
    }
}
