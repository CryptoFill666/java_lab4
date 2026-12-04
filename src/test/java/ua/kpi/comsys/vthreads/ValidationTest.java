package ua.kpi.comsys.vthreads;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class ValidationTest {

    static Stream<SensorQuery> invalidQueries() {
        return Stream.of(
                new SensorQuery(null, "TEMPERATURE"),
                new SensorQuery("", "TEMPERATURE"),
                new SensorQuery("DEV-", "TEMPERATURE"),
                new SensorQuery("DEV-ABC", "TEMPERATURE"),          // 3 символи: замало
                new SensorQuery("DEV-ABCDEFGHI", "TEMPERATURE"),    // 9 символів: забагато
                new SensorQuery("dev-iot01", "TEMPERATURE"),        // нижній регістр
                new SensorQuery("DEV-IOT_1", "TEMPERATURE"),        // недопустимий символ
                new SensorQuery("XXX-IOT01", "TEMPERATURE"),        // інший префікс
                new SensorQuery(" DEV-IOT01", "TEMPERATURE"),       // пробіл на початку
                new SensorQuery("DEV-IOT01 ", "TEMPERATURE"),       // пробіл у кінці
                new SensorQuery("DEV-IOT01", null),
                new SensorQuery("DEV-IOT01", ""),
                new SensorQuery("DEV-IOT01", "temperature"),        // регістр має значення
                new SensorQuery("DEV-IOT01", "HUMIDITY "),
                new SensorQuery("DEV-IOT01", "WIND"));
    }

    static Stream<SensorQuery> validQueries() {
        return Stream.of(
                new SensorQuery("DEV-IOT01", "TEMPERATURE"),
                new SensorQuery("DEV-SENSOR99", "HUMIDITY"),
                new SensorQuery("DEV-ABCD", "PRESSURE"),            // мінімум: 4 символи
                new SensorQuery("DEV-ABCDEFGH", "VOLTAGE"),         // максимум: 8 символів
                new SensorQuery("DEV-0000", "VOLTAGE"));
    }

    @ParameterizedTest
    @MethodSource("invalidQueries")
    void validatorRejectsInvalidQuery(SensorQuery query) {
        assertThrows(IllegalArgumentException.class, () -> QueryValidator.validate(query));
    }

    @ParameterizedTest
    @MethodSource("validQueries")
    void validatorAcceptsValidQuery(SensorQuery query) {
        assertDoesNotThrow(() -> QueryValidator.validate(query));
    }

    @Test
    void validatorRejectsNullQuery() {
        assertThrows(IllegalArgumentException.class, () -> QueryValidator.validate(null));
    }

    @ParameterizedTest
    @MethodSource("invalidQueries")
    void everyImplementationRejectsInvalidQuery(SensorQuery query) {
        for (Impl impl : Impl.values()) {
            try (var aggregator = impl.createWithFastSimulatedReplicas()) {
                assertThrows(IllegalArgumentException.class, () -> aggregator.fetchFastestMetric(query),
                        impl.name());
            }
        }
    }

    @Test
    void everyImplementationRejectsNullQuery() {
        for (Impl impl : Impl.values()) {
            try (var aggregator = impl.createWithFastSimulatedReplicas()) {
                assertThrows(IllegalArgumentException.class, () -> aggregator.fetchFastestMetric(null), impl.name());
            }
        }
    }

    @ParameterizedTest
    @MethodSource("validQueries")
    void everyImplementationAcceptsValidQuery(SensorQuery query) {
        for (Impl impl : Impl.values()) {
            try (var aggregator = impl.createWithFastSimulatedReplicas()) {
                assertDoesNotThrow(() -> aggregator.fetchFastestMetric(query), impl.name());
            }
        }
    }

    // ---------- конструктори агрегаторів ----------

    @Test
    void aggregatorsRejectNullOrEmptyReplicas() {
        assertThrows(IllegalArgumentException.class, () -> new VirtualThreadTelemetryAggregator(null));
        assertThrows(IllegalArgumentException.class, () -> new VirtualThreadTelemetryAggregator(List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new ThreadPoolTelemetryAggregator(List.of(), 10));
        assertThrows(IllegalArgumentException.class,
                () -> new CompletableFutureTelemetryAggregator(null, 10));
        assertThrows(IllegalArgumentException.class,
                () -> new VirtualThreadTelemetryAggregator(java.util.Arrays.asList((SensorReplica) null)));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void pooledAggregatorsRejectNonPositivePoolSize(int poolSize) {
        List<SensorReplica> replicas = SimulatedSensorReplica.defaultReplicas();
        assertThrows(IllegalArgumentException.class, () -> new ThreadPoolTelemetryAggregator(replicas, poolSize));
        assertThrows(IllegalArgumentException.class,
                () -> new CompletableFutureTelemetryAggregator(replicas, poolSize));
    }

    @Test
    void defaultConstructorsCreateWorkingAggregators() {
        try (var a = new ThreadPoolTelemetryAggregator();
                var b = new CompletableFutureTelemetryAggregator();
                var c = new VirtualThreadTelemetryAggregator()) {
            assertDoesNotThrow(() -> a.fetchFastestMetric(new SensorQuery("DEV-IOT01", "VOLTAGE")));
            assertDoesNotThrow(() -> b.fetchFastestMetric(new SensorQuery("DEV-IOT01", "VOLTAGE")));
            assertDoesNotThrow(() -> c.fetchFastestMetric(new SensorQuery("DEV-IOT01", "VOLTAGE")));
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  "})
    void simulatedReplicaRejectsBlankName(String name) {
        assertThrows(IllegalArgumentException.class, () -> new SimulatedSensorReplica(name, 1, 2));
    }

    @Test
    void simulatedReplicaRejectsInvalidDelayRange() {
        assertThrows(IllegalArgumentException.class, () -> new SimulatedSensorReplica("R", -1, 5));
        assertThrows(IllegalArgumentException.class, () -> new SimulatedSensorReplica("R", 10, 5));
    }
}
