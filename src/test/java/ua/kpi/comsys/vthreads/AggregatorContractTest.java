package ua.kpi.comsys.vthreads;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.ArrayList;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Поведінка, яку мають забезпечувати всі три реалізації. */
@Timeout(15)
class AggregatorContractTest {

    private static final SensorQuery QUERY = new SensorQuery("DEV-IOT01", "TEMPERATURE");

    @ParameterizedTest
    @EnumSource(Impl.class)
    void returnsPingOfTheFastestReplica(Impl impl) {
        List<SensorReplica> replicas = List.of(
                StubReplica.succeedingAfter("Replica-A", 400),
                StubReplica.succeedingAfter("Replica-B", 20),
                StubReplica.succeedingAfter("Replica-C", 400));
        try (var aggregator = impl.create(replicas)) {
            TelemetryReport report = aggregator.fetchFastestMetric(QUERY);
            assertEquals("Replica-B", report.fastestPing().replicaNode());
            assertEquals("DEV-IOT01", report.fastestPing().deviceId());
        }
    }

    @ParameterizedTest
    @EnumSource(Impl.class)
    void reportContainsQueryTraceIdAndLatency(Impl impl) {
        List<SensorReplica> replicas = List.of(StubReplica.succeedingAfter("Replica-A", 50));
        try (var aggregator = impl.create(replicas)) {
            TelemetryReport report = aggregator.fetchFastestMetric(QUERY);
            assertSame(QUERY, report.query());
            assertTrue(report.traceId().matches("TRACE-IOT-[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}"),
                    report.traceId());
            assertTrue(report.totalLatencyMs() >= 40, "latency = " + report.totalLatencyMs());
            assertNotNull(report.fastestPing().timestamp());
        }
    }

    @ParameterizedTest
    @EnumSource(Impl.class)
    void traceIdsAreUnique(Impl impl) {
        try (var aggregator = impl.createWithFastSimulatedReplicas()) {
            String first = aggregator.fetchFastestMetric(QUERY).traceId();
            String second = aggregator.fetchFastestMetric(QUERY).traceId();
            assertFalse(first.equals(second));
        }
    }

    @ParameterizedTest
    @EnumSource(Impl.class)
    void doesNotWaitForSlowReplicas(Impl impl) {
        List<SensorReplica> replicas = List.of(
                StubReplica.succeedingAfter("Replica-A", 20),
                StubReplica.succeedingAfter("Replica-B", 3_000),
                StubReplica.succeedingAfter("Replica-C", 3_000));
        try (var aggregator = impl.create(replicas)) {
            long start = System.nanoTime();
            aggregator.fetchFastestMetric(QUERY);
            long elapsedMs = (System.nanoTime() - start) / 1_000_000;
            assertTrue(elapsedMs < 1_500, "elapsed = " + elapsedMs + " ms");
        }
    }

    @ParameterizedTest
    @EnumSource(Impl.class)
    void cancelsSlowReplicasAfterFirstResponse(Impl impl) throws InterruptedException {
        StubReplica fast = StubReplica.succeedingAfter("Replica-A", 20);
        StubReplica slowB = StubReplica.succeedingAfter("Replica-B", 5_000);
        StubReplica slowC = StubReplica.succeedingAfter("Replica-C", 5_000);
        try (var aggregator = impl.create(List.of(fast, slowB, slowC))) {
            aggregator.fetchFastestMetric(QUERY);

            long deadline = System.nanoTime() + 2_000_000_000L;
            while ((!slowB.interrupted.get() || !slowC.interrupted.get()) && System.nanoTime() < deadline) {
                Thread.sleep(10);
            }
            assertTrue(slowB.interrupted.get(), "Replica-B must be interrupted");
            assertTrue(slowC.interrupted.get(), "Replica-C must be interrupted");
            assertFalse(fast.interrupted.get());
        }
    }

    @ParameterizedTest
    @EnumSource(Impl.class)
    void failedFastReplicaIsIgnoredAndNextSuccessfulWins(Impl impl) {
        List<SensorReplica> replicas = List.of(
                StubReplica.failingAfter("Replica-A", 0),
                StubReplica.succeedingAfter("Replica-B", 60),
                StubReplica.succeedingAfter("Replica-C", 300));
        try (var aggregator = impl.create(replicas)) {
            assertEquals("Replica-B", aggregator.fetchFastestMetric(QUERY).fastestPing().replicaNode());
        }
    }

    @ParameterizedTest
    @EnumSource(Impl.class)
    void throwsWhenAllReplicasFail(Impl impl) {
        List<SensorReplica> replicas = List.of(
                StubReplica.failingAfter("Replica-A", 0),
                StubReplica.failingAfter("Replica-B", 10),
                StubReplica.failingAfter("Replica-C", 20));
        try (var aggregator = impl.create(replicas)) {
            ReplicasUnavailableException ex =
                    assertThrows(ReplicasUnavailableException.class, () -> aggregator.fetchFastestMetric(QUERY));
            assertNotNull(ex.getCause());
        }
    }

    @ParameterizedTest
    @EnumSource(Impl.class)
    void singleReplicaWorks(Impl impl) {
        try (var aggregator = impl.create(List.of(StubReplica.succeedingAfter("Only", 5)))) {
            assertEquals("Only", aggregator.fetchFastestMetric(QUERY).fastestPing().replicaNode());
        }
    }

    @ParameterizedTest
    @EnumSource(Impl.class)
    void worksWithDefaultSimulatedReplicasWithinSpecifiedDelays(Impl impl) {
        try (var aggregator = impl.create(SimulatedSensorReplica.defaultReplicas())) {
            TelemetryReport report = aggregator.fetchFastestMetric(QUERY);
            assertTrue(report.totalLatencyMs() >= 95 && report.totalLatencyMs() < 1_500,
                    "latency = " + report.totalLatencyMs());
        }
    }

    @ParameterizedTest
    @EnumSource(Impl.class)
    void handlesManyConcurrentRequests(Impl impl) throws Exception {
        try (var aggregator = impl.createWithFastSimulatedReplicas();
                ExecutorService clients = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<TelemetryReport>> futures = new ArrayList<>();
            for (int i = 0; i < 300; i++) {
                futures.add(clients.submit(() -> aggregator.fetchFastestMetric(QUERY)));
            }
            for (Future<TelemetryReport> future : futures) {
                assertNotNull(future.get().fastestPing());
            }
        }
    }

    @ParameterizedTest
    @EnumSource(Impl.class)
    void replicasRunOnExpectedThreadKind(Impl impl) {
        StubReplica replica = StubReplica.succeedingAfter("Replica-A", 5);
        try (var aggregator = impl.create(List.of(replica))) {
            aggregator.fetchFastestMetric(QUERY);
            assertNotNull(replica.executedOn);
            assertEquals(impl == Impl.VIRTUAL_THREADS, replica.executedOn.isVirtual());
        }
    }

    @ParameterizedTest
    @EnumSource(Impl.class)
    void closeIsIdempotent(Impl impl) {
        var aggregator = impl.createWithFastSimulatedReplicas();
        aggregator.fetchFastestMetric(QUERY);
        aggregator.close();
        aggregator.close();
    }

    @ParameterizedTest
    @EnumSource(Impl.class)
    void callerRemainsUsableAfterExecutionException(Impl impl) {
        // після збою всіх реплік той самий агрегатор продовжує працювати
        try (var aggregator = impl.create(List.of(StubReplica.failingAfter("Replica-A", 0)))) {
            assertThrows(ReplicasUnavailableException.class, () -> aggregator.fetchFastestMetric(QUERY));
            assertThrows(ReplicasUnavailableException.class, () -> aggregator.fetchFastestMetric(QUERY));
        }
    }
}
