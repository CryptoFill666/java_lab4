package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Спільна частина трьох реалізацій: валідація, traceId, вимір часу та формування звіту.
 * Підкласи відрізняються лише способом паралельного опитування реплік
 * ({@link #queryReplicas(SensorQuery)}).
 */
public abstract class AbstractTelemetryAggregator implements NetworkTelemetryAggregator, AutoCloseable {

    protected final List<SensorReplica> replicas;

    protected AbstractTelemetryAggregator(List<SensorReplica> replicas) {
        if (replicas == null || replicas.isEmpty() || replicas.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("replicas must be a non-empty list without nulls");
        }
        this.replicas = List.copyOf(replicas);
    }

    @Override
    public final TelemetryReport fetchFastestMetric(SensorQuery query) {
        QueryValidator.validate(query);
        long start = System.nanoTime();
        SensorPing fastest = queryReplicas(query);
        return buildReport(query, fastest, start);
    }

    /**
     * Паралельно опитує всі репліки й повертає першу успішну відповідь; решту підзадач скасовує.
     *
     * @throws ReplicasUnavailableException якщо всі репліки завершилися помилкою
     */
    protected abstract SensorPing queryReplicas(SensorQuery query);

    /** Звільняє потоки/пули. Безпечно викликати повторно. */
    @Override
    public abstract void close();

    protected static TelemetryReport buildReport(SensorQuery query, SensorPing fastest, long startNanos) {
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
        return new TelemetryReport("TRACE-IOT-" + UUID.randomUUID(), query, fastest, elapsedMs);
    }

    /**
     * {@link ExecutorService#invokeAny}: повертає результат першого успішного завдання й скасовує
     * (з interrupt) решту, тому повільні репліки не витрачають ресурси.
     */
    protected final SensorPing invokeAnyReplica(ExecutorService executor, SensorQuery query) {
        List<Callable<SensorPing>> tasks = replicas.stream()
                .<Callable<SensorPing>>map(replica -> () -> replica.fetch(query))
                .toList();
        try {
            return executor.invokeAny(tasks);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for replicas", e);
        } catch (ExecutionException e) {
            throw new ReplicasUnavailableException("All replicas failed", e.getCause());
        }
    }

    protected static void shutdownAndAwait(ExecutorService executor) {
        executor.shutdownNow();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Executor did not terminate in time");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
