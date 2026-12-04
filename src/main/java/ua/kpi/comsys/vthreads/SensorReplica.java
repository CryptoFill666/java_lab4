package ua.kpi.comsys.vthreads;

/** Репліка сервера даних. Метод блокуючий (імітація мережевого I/O) і має реагувати на interrupt. */
public interface SensorReplica {

    String name();

    SensorPing fetch(SensorQuery query) throws InterruptedException;
}
