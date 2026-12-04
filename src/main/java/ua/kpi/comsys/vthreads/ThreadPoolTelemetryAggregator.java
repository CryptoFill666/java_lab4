package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Підхід 1: класична модель. Фіксований {@link ThreadPoolExecutor} із платформних потоків ОС;
 * кожен потік блокується на час I/O. Пропускна здатність обмежена розміром пулу.
 */
public final class ThreadPoolTelemetryAggregator extends AbstractTelemetryAggregator {

    public static final int DEFAULT_POOL_SIZE = 10;

    private final ThreadPoolExecutor pool;

    public ThreadPoolTelemetryAggregator() {
        this(SimulatedSensorReplica.defaultReplicas(), DEFAULT_POOL_SIZE);
    }

    public ThreadPoolTelemetryAggregator(List<SensorReplica> replicas, int poolSize) {
        super(replicas);
        if (poolSize <= 0) {
            throw new IllegalArgumentException("poolSize must be greater than 0");
        }
        this.pool = new ThreadPoolExecutor(poolSize, poolSize, 0L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(), namedDaemonThreads("telemetry-pool-"));
    }

    @Override
    protected SensorPing queryReplicas(SensorQuery query) {
        return invokeAnyReplica(pool, query);
    }

    @Override
    public void close() {
        shutdownAndAwait(pool);
    }

    static ThreadFactory namedDaemonThreads(String prefix) {
        AtomicInteger counter = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }
}
