package ua.kpi.comsys.vthreads;

/** Метрики одного підходу за фазу виконання. */
public record BenchmarkResult(
        String name,
        int requests,
        int failed,
        double totalSeconds,
        double throughputOpsPerSec,
        double p50Ms,
        double p95Ms,
        double p99Ms,
        int peakPlatformThreads,
        long platformThreadsStarted,
        long heapUsedMb,
        long heapPeakMb) {
}
