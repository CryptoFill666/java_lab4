package ua.kpi.comsys.vthreads;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;

/** Керована репліка для тестів: фіксована затримка, успіх або збій, фіксація interrupt і потоку. */
final class StubReplica implements SensorReplica {

    private final String name;
    private final long delayMs;
    private final boolean failing;

    final AtomicBoolean interrupted = new AtomicBoolean();
    volatile Thread executedOn;

    private StubReplica(String name, long delayMs, boolean failing) {
        this.name = name;
        this.delayMs = delayMs;
        this.failing = failing;
    }

    static StubReplica succeedingAfter(String name, long delayMs) {
        return new StubReplica(name, delayMs, false);
    }

    static StubReplica failingAfter(String name, long delayMs) {
        return new StubReplica(name, delayMs, true);
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public SensorPing fetch(SensorQuery query) throws InterruptedException {
        executedOn = Thread.currentThread();
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException e) {
            interrupted.set(true);
            throw e;
        }
        if (failing) {
            throw new IllegalStateException(name + " is down");
        }
        return new SensorPing(query.deviceId(), name, 42.0, Instant.now());
    }
}
