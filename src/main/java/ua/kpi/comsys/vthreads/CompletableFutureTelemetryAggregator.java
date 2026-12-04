package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Підхід 2: асинхронна модель на {@link CompletableFuture}. Підзадачі запускаються через
 * {@code runAsync} на обмеженому пулі платформних потоків, а результат складається з ланцюжка
 * {@code thenApply/whenComplete} без блокування. Блокування є лише на межі синхронного API
 * ({@link #fetchFastestMetric}); неблокуючий варіант: {@link #fetchFastestMetricAsync}.
 *
 * <p>Нюанс: {@code CompletableFuture.cancel(true)} НЕ перериває потік, що виконує завдання.
 * Тому тіло репліки загорнуте у {@link FutureTask}: його {@code cancel(true)} робить interrupt,
 * і повільні репліки справді припиняють роботу, коли перша відповідь уже отримана.
 */
public final class CompletableFutureTelemetryAggregator extends AbstractTelemetryAggregator {

    private final ThreadPoolExecutor pool;

    public CompletableFutureTelemetryAggregator() {
        this(SimulatedSensorReplica.defaultReplicas(), ThreadPoolTelemetryAggregator.DEFAULT_POOL_SIZE);
    }

    public CompletableFutureTelemetryAggregator(List<SensorReplica> replicas, int poolSize) {
        super(replicas);
        if (poolSize <= 0) {
            throw new IllegalArgumentException("poolSize must be greater than 0");
        }
        this.pool = new ThreadPoolExecutor(poolSize, poolSize, 0L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(), ThreadPoolTelemetryAggregator.namedDaemonThreads("telemetry-cf-"));
    }

    /** Неблокуючий варіант: звіт буде готовий, коли відповість перша успішна репліка. */
    public CompletableFuture<TelemetryReport> fetchFastestMetricAsync(SensorQuery query) {
        QueryValidator.validate(query);
        long start = System.nanoTime();
        return queryReplicasAsync(query).thenApply(fastest -> buildReport(query, fastest, start));
    }

    @Override
    protected SensorPing queryReplicas(SensorQuery query) {
        CompletableFuture<SensorPing> fastest = queryReplicasAsync(query);
        try {
            return fastest.get();
        } catch (InterruptedException e) {
            fastest.cancel(true); // скасує й усі підзадачі
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for replicas", e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof ReplicasUnavailableException unavailable) {
                throw unavailable;
            }
            throw new ReplicasUnavailableException("All replicas failed", e.getCause());
        }
    }

    private CompletableFuture<SensorPing> queryReplicasAsync(SensorQuery query) {
        List<FutureTask<SensorPing>> tasks = replicas.stream()
                .map(replica -> new FutureTask<>((Callable<SensorPing>) () -> replica.fetch(query)))
                .toList();

        CompletableFuture<SensorPing> fastest = new CompletableFuture<>();
        // Щойно результат визначено (успіх, збій усіх або скасування), решту підзадач переривають.
        fastest.whenComplete((ping, error) -> tasks.forEach(task -> task.cancel(true)));

        AtomicInteger failures = new AtomicInteger();
        for (FutureTask<SensorPing> task : tasks) {
            CompletableFuture.runAsync(task, pool)
                    .thenApply(ignored -> resultOf(task))
                    .whenComplete((ping, error) -> {
                        if (error == null) {
                            fastest.complete(ping); // перша успішна перемагає, наступні ігноруються
                        } else if (failures.incrementAndGet() == tasks.size()) {
                            fastest.completeExceptionally(
                                    new ReplicasUnavailableException("All replicas failed", unwrap(error)));
                        }
                    });
        }
        return fastest;
    }

    private static SensorPing resultOf(FutureTask<SensorPing> task) {
        return switch (task.state()) {
            case SUCCESS -> task.resultNow();
            case FAILED -> throw new CompletionException(task.exceptionNow());
            case CANCELLED -> throw new CancellationException("Replica call was cancelled");
            case RUNNING -> throw new IllegalStateException("Task must be done at this point");
        };
    }

    private static Throwable unwrap(Throwable error) {
        return error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
    }

    @Override
    public void close() {
        shutdownAndAwait(pool);
    }
}
