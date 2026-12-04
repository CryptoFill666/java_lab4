package ua.kpi.comsys.vthreads;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Підхід 3: віртуальні потоки. Кожне опитування репліки виконується у власному легковаговому
 * потоці ({@link Executors#newVirtualThreadPerTaskExecutor()}). Блокуючий {@code Thread.sleep}
 * лише паркує віртуальний потік і не займає потік ОС, тому пул не є вузьким місцем.
 */
public final class VirtualThreadTelemetryAggregator extends AbstractTelemetryAggregator {

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public VirtualThreadTelemetryAggregator() {
        this(SimulatedSensorReplica.defaultReplicas());
    }

    public VirtualThreadTelemetryAggregator(List<SensorReplica> replicas) {
        super(replicas);
    }

    @Override
    protected SensorPing queryReplicas(SensorQuery query) {
        return invokeAnyReplica(executor, query);
    }

    @Override
    public void close() {
        executor.shutdownNow(); // interrupt для завислих завдань
        executor.close();       // чекає завершення всіх віртуальних потоків
    }
}
