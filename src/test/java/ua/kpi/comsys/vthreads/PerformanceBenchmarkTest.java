package ua.kpi.comsys.vthreads;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PerformanceBenchmarkTest {

    @Test
    void percentileUsesNearestRank() {
        long[] sortedNanos = new long[100];
        for (int i = 0; i < 100; i++) {
            sortedNanos[i] = (i + 1) * 1_000_000L; // 1..100 мс
        }
        assertEquals(50.0, PerformanceBenchmarkMain.percentileMs(sortedNanos, 50));
        assertEquals(95.0, PerformanceBenchmarkMain.percentileMs(sortedNanos, 95));
        assertEquals(99.0, PerformanceBenchmarkMain.percentileMs(sortedNanos, 99));
        assertEquals(100.0, PerformanceBenchmarkMain.percentileMs(sortedNanos, 100));
        assertEquals(1.0, PerformanceBenchmarkMain.percentileMs(sortedNanos, 0));
    }

    @Test
    void percentileOfEmptyAndSingleElement() {
        assertEquals(0.0, PerformanceBenchmarkMain.percentileMs(new long[0], 99));
        assertEquals(7.0, PerformanceBenchmarkMain.percentileMs(new long[] {7_000_000L}, 99));
    }

    @Test
    void usedHeapIsPositive() {
        assertTrue(PerformanceBenchmarkMain.usedHeapMb() > 0);
    }

    @Test
    void configDefaultsMatchSpecification() {
        BenchmarkConfig config = BenchmarkConfig.parse(new String[0]);
        assertEquals(1_000, config.warmupRequests());
        assertEquals(10_000, config.requests());
        assertEquals(BenchmarkConfig.DEFAULT_POOL_SIZE, config.poolSize());
        assertEquals(config, BenchmarkConfig.defaults());
    }

    @Test
    void configParsesArguments() {
        BenchmarkConfig config = BenchmarkConfig.parse(new String[] {"--warmup=5", "--requests=50", "--pool-size=10"});
        assertEquals(new BenchmarkConfig(5, 50, 10), config);
    }

    @ParameterizedTest
    @ValueSource(strings = {"--requests=0", "--requests=-1", "--pool-size=0", "--warmup=-1",
            "--requests=abc", "--unknown=1", "requests=10"})
    void configRejectsInvalidArguments(String arg) {
        assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.parse(new String[] {arg}));
    }

    @Test
    @Timeout(30)
    void benchmarkRunsAllThreeApproachesAndProducesConsistentMetrics() {
        BenchmarkConfig config = new BenchmarkConfig(10, 100, 20);
        List<BenchmarkResult> results = List.of(
                PerformanceBenchmarkMain.benchmark("pool", () -> new ThreadPoolTelemetryAggregator(
                        SimulatedSensorReplica.replicas(2, 8), config.poolSize()), config),
                PerformanceBenchmarkMain.benchmark("cf", () -> new CompletableFutureTelemetryAggregator(
                        SimulatedSensorReplica.replicas(2, 8), config.poolSize()), config),
                PerformanceBenchmarkMain.benchmark("virtual", () -> new VirtualThreadTelemetryAggregator(
                        SimulatedSensorReplica.replicas(2, 8)), config));

        for (BenchmarkResult r : results) {
            assertEquals(0, r.failed(), r.name());
            assertEquals(100, r.requests());
            assertTrue(r.throughputOpsPerSec() > 0, r.name());
            assertTrue(r.p50Ms() > 0 && r.p50Ms() <= r.p95Ms() && r.p95Ms() <= r.p99Ms(), r.name());
            assertTrue(r.peakPlatformThreads() > 0, r.name());
            assertTrue(r.heapUsedMb() > 0 && r.heapPeakMb() >= r.heapUsedMb(), r.name());
        }
        // класичний підхід справді створює потоки пулу, віртуальний - майже ні
        assertTrue(results.get(0).platformThreadsStarted() >= config.poolSize() / 2);

        String report = PerformanceBenchmarkMain.formatReport(results, config);
        assertTrue(report.contains("pool") && report.contains("cf") && report.contains("virtual"));
        assertTrue(report.contains("ops/sec") && report.contains("p99"));
        assertTrue(report.contains("Summary"));
    }
}
