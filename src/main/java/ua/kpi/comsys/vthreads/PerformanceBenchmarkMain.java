package ua.kpi.comsys.vthreads;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Навантажувальний бенчмарк трьох реалізацій {@link NetworkTelemetryAggregator}.
 *
 * <p>Для кожного підходу: розігрів (за замовчуванням 1 000 запитів), далі 10 000 одночасних
 * запитів від клієнтів-віртуальних потоків (однаковий генератор навантаження для всіх підходів).
 * Вимірюються: загальний час, throughput (ops/s), latency p50/p95/p99, пік платформних потоків
 * ({@code ThreadMXBean.getPeakThreadCount()}) та використання heap.
 *
 * <p>Запуск: {@code ./gradlew run} або {@code ./gradlew run --args="--pool-size=10"}.
 */
public final class PerformanceBenchmarkMain {

    private static final String[] METRICS = {"TEMPERATURE", "HUMIDITY", "PRESSURE", "VOLTAGE"};
    private static final long MB = 1024 * 1024;

    private PerformanceBenchmarkMain() {
    }

    public static void main(String[] args) {
        BenchmarkConfig config = BenchmarkConfig.parse(args);
        System.out.printf(Locale.US,
                "Benchmark: warm-up=%d, requests=%d, pool-size=%d, CPU cores=%d, Java %s%n",
                config.warmupRequests(), config.requests(), config.poolSize(),
                Runtime.getRuntime().availableProcessors(), Runtime.version());

        List<BenchmarkResult> results = new ArrayList<>();
        results.add(benchmark("ThreadPool (" + config.poolSize() + " threads)",
                () -> new ThreadPoolTelemetryAggregator(
                        SimulatedSensorReplica.defaultReplicas(), config.poolSize()), config));
        results.add(benchmark("CompletableFuture (" + config.poolSize() + " threads)",
                () -> new CompletableFutureTelemetryAggregator(
                        SimulatedSensorReplica.defaultReplicas(), config.poolSize()), config));
        results.add(benchmark("Virtual Threads",
                () -> new VirtualThreadTelemetryAggregator(SimulatedSensorReplica.defaultReplicas()), config));

        System.out.println();
        System.out.println(formatReport(results, config));
    }

    /** Повний цикл для одного підходу: розігрів, вимірювання, метрики. Ресурси закриваються завжди. */
    static BenchmarkResult benchmark(
            String name, Supplier<? extends AbstractTelemetryAggregator> factory, BenchmarkConfig config) {
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        System.gc();
        long startedBefore = threads.getTotalStartedThreadCount();

        try (AbstractTelemetryAggregator aggregator = factory.get()) {
            System.out.printf(Locale.US, "[%s] warm-up (%d requests)...%n", name, config.warmupRequests());
            runPhase(aggregator, config.warmupRequests());

            System.out.printf(Locale.US, "[%s] execution (%d requests)...%n", name, config.requests());
            threads.resetPeakThreadCount();
            HeapSampler heapSampler = HeapSampler.start();
            AtomicInteger failed = new AtomicInteger();

            long start = System.nanoTime();
            long[] latenciesNanos = runPhase(aggregator, config.requests(), failed);
            long elapsedNanos = System.nanoTime() - start;

            long heapPeak = heapSampler.stop();
            long heapUsed = usedHeapMb();
            int peakThreads = threads.getPeakThreadCount();
            long started = threads.getTotalStartedThreadCount() - startedBefore;

            Arrays.sort(latenciesNanos);
            double seconds = elapsedNanos / 1_000_000_000.0;
            return new BenchmarkResult(name, config.requests(), failed.get(), seconds,
                    config.requests() / seconds,
                    percentileMs(latenciesNanos, 50), percentileMs(latenciesNanos, 95),
                    percentileMs(latenciesNanos, 99),
                    peakThreads, started, heapUsed, Math.max(heapPeak, heapUsed));
        }
    }

    private static long[] runPhase(NetworkTelemetryAggregator aggregator, int count) {
        return runPhase(aggregator, count, new AtomicInteger());
    }

    /**
     * Запускає {@code count} одночасних запитів. Клієнти: віртуальні потоки (дешеві, тому
     * навантаження створюється однаково для всіх підходів). Повертає латентність кожного запиту.
     */
    private static long[] runPhase(NetworkTelemetryAggregator aggregator, int count, AtomicInteger failed) {
        long[] latencies = new long[count];
        try (ExecutorService clients = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < count; i++) {
                int index = i;
                clients.execute(() -> {
                    SensorQuery query = randomQuery();
                    long start = System.nanoTime();
                    try {
                        aggregator.fetchFastestMetric(query);
                        latencies[index] = System.nanoTime() - start;
                    } catch (RuntimeException e) {
                        failed.incrementAndGet();
                        latencies[index] = System.nanoTime() - start;
                    }
                });
            }
        } // close() чекає завершення всіх клієнтів
        return latencies;
    }

    private static SensorQuery randomQuery() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        String deviceId = "DEV-IOT" + String.format(Locale.ROOT, "%02d", random.nextInt(100));
        return new SensorQuery(deviceId, METRICS[random.nextInt(METRICS.length)]);
    }

    /** Heap у мегабайтах за формулою з умови завдання. */
    static long usedHeapMb() {
        Runtime runtime = Runtime.getRuntime();
        return (runtime.totalMemory() - runtime.freeMemory()) / MB;
    }

    /** Перцентиль за методом nearest-rank. Масив має бути відсортований за зростанням (наносекунди). */
    static double percentileMs(long[] sortedNanos, double percentile) {
        if (sortedNanos.length == 0) {
            return 0.0;
        }
        int rank = (int) Math.ceil(percentile / 100.0 * sortedNanos.length);
        int index = Math.min(Math.max(rank, 1), sortedNanos.length) - 1;
        return sortedNanos[index] / 1_000_000.0;
    }

    static String formatReport(List<BenchmarkResult> results, BenchmarkConfig config) {
        StringBuilder out = new StringBuilder();
        out.append(String.format(Locale.US,
                "=== Comparison report: %d requests, warm-up %d ===%n", config.requests(), config.warmupRequests()));
        out.append(String.format(Locale.US, "%-32s %9s %11s %9s %9s %9s %10s %9s %8s %8s %6s%n",
                "Approach", "Total, s", "ops/sec", "p50, ms", "p95, ms", "p99, ms",
                "Peak thr.", "Started", "Heap MB", "HeapPk", "Fail"));
        for (BenchmarkResult r : results) {
            out.append(String.format(Locale.US, "%-32s %9.2f %11.1f %9.1f %9.1f %9.1f %10d %9d %8d %8d %6d%n",
                    r.name(), r.totalSeconds(), r.throughputOpsPerSec(), r.p50Ms(), r.p95Ms(), r.p99Ms(),
                    r.peakPlatformThreads(), r.platformThreadsStarted(), r.heapUsedMb(), r.heapPeakMb(),
                    r.failed()));
        }
        out.append(System.lineSeparator());
        out.append("Peak thr. = ThreadMXBean.getPeakThreadCount() during the execution phase (includes baseline JVM threads);")
                .append(System.lineSeparator())
                .append("Started = platform threads created by the approach (warm-up + execution); ")
                .append("Heap MB = (total - free) after the phase; HeapPk = maximum seen by sampling.")
                .append(System.lineSeparator());

        if (results.size() >= 2) {
            BenchmarkResult virtual = results.getLast();
            out.append(System.lineSeparator()).append("Summary:").append(System.lineSeparator());
            for (BenchmarkResult other : results.subList(0, results.size() - 1)) {
                out.append(String.format(Locale.US,
                        "- %s vs %s: throughput x%.1f, p99 latency x%.2f (lower is better), peak threads %d vs %d%n",
                        virtual.name(), other.name(),
                        virtual.throughputOpsPerSec() / other.throughputOpsPerSec(),
                        virtual.p99Ms() / other.p99Ms(),
                        virtual.peakPlatformThreads(), other.peakPlatformThreads()));
            }
        }
        return out.toString();
    }

    /** Фоновий семплер heap на віртуальному потоці (не збільшує кількість платформних потоків). */
    private static final class HeapSampler {

        private final AtomicLong peakMb = new AtomicLong(usedHeapMb());
        private final AtomicBoolean running = new AtomicBoolean(true);
        private final Thread thread;

        private HeapSampler() {
            thread = Thread.ofVirtual().name("heap-sampler").unstarted(() -> {
                try {
                    while (running.get()) {
                        peakMb.accumulateAndGet(usedHeapMb(), Math::max);
                        Thread.sleep(25);
                    }
                } catch (InterruptedException ignored) {
                    // зупинка семплера
                }
            });
        }

        static HeapSampler start() {
            HeapSampler sampler = new HeapSampler();
            sampler.thread.start();
            return sampler;
        }

        long stop() {
            running.set(false);
            thread.interrupt();
            try {
                thread.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return peakMb.get();
        }
    }
}
