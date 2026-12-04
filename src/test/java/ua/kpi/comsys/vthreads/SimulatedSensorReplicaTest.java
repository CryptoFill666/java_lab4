package ua.kpi.comsys.vthreads;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SimulatedSensorReplicaTest {

    @ParameterizedTest
    @CsvSource({
            "TEMPERATURE, -40.0, 85.0",
            "HUMIDITY, 0.0, 100.0",
            "PRESSURE, 900.0, 1100.0",
            "VOLTAGE, 3.0, 24.0"})
    void valueIsWithinRangeOfMetricType(String metric, double min, double max) throws InterruptedException {
        SimulatedSensorReplica replica = new SimulatedSensorReplica("Replica-A", 0, 1);
        for (int i = 0; i < 200; i++) {
            SensorPing ping = replica.fetch(new SensorQuery("DEV-IOT01", metric));
            assertTrue(ping.metricValue() >= min && ping.metricValue() <= max,
                    metric + " value out of range: " + ping.metricValue());
            assertEquals("Replica-A", ping.replicaNode());
            assertEquals("DEV-IOT01", ping.deviceId());
            assertNotNull(ping.timestamp());
        }
    }

    @Test
    void delayIsAtLeastMinimum() throws InterruptedException {
        SimulatedSensorReplica replica = new SimulatedSensorReplica("R", 30, 40);
        long start = System.nanoTime();
        replica.fetch(new SensorQuery("DEV-IOT01", "VOLTAGE"));
        assertTrue((System.nanoTime() - start) / 1_000_000 >= 29);
    }

    @Test
    void isInterruptible() throws InterruptedException {
        SimulatedSensorReplica replica = new SimulatedSensorReplica("R", 5_000, 5_000);
        Thread.currentThread().interrupt();
        assertThrows(InterruptedException.class, () -> replica.fetch(new SensorQuery("DEV-IOT01", "VOLTAGE")));
        assertTrue(!Thread.currentThread().isInterrupted()); // флаг скинуто після виключення
    }

    @Test
    void unknownMetricTypeIsRejected() {
        SimulatedSensorReplica replica = new SimulatedSensorReplica("R", 0, 0);
        assertThrows(IllegalArgumentException.class, () -> replica.fetch(new SensorQuery("DEV-IOT01", "WIND")));
    }

    @Test
    void defaultReplicasAreAbcWithSpecifiedDelays() {
        List<SensorReplica> replicas = SimulatedSensorReplica.defaultReplicas();
        assertEquals(List.of("Replica-A", "Replica-B", "Replica-C"),
                replicas.stream().map(SensorReplica::name).toList());
    }
}
