package ua.kpi.comsys.vthreads;

import java.util.List;

/** Фабрика для параметризованих тестів: одна й та сама поведінка має виконуватись у всіх трьох реалізаціях. */
enum Impl {
    THREAD_POOL {
        @Override
        AbstractTelemetryAggregator create(List<SensorReplica> replicas) {
            return new ThreadPoolTelemetryAggregator(replicas, 10);
        }
    },
    COMPLETABLE_FUTURE {
        @Override
        AbstractTelemetryAggregator create(List<SensorReplica> replicas) {
            return new CompletableFutureTelemetryAggregator(replicas, 10);
        }
    },
    VIRTUAL_THREADS {
        @Override
        AbstractTelemetryAggregator create(List<SensorReplica> replicas) {
            return new VirtualThreadTelemetryAggregator(replicas);
        }
    };

    abstract AbstractTelemetryAggregator create(List<SensorReplica> replicas);

    AbstractTelemetryAggregator createWithFastSimulatedReplicas() {
        return create(SimulatedSensorReplica.replicas(1, 5));
    }
}
