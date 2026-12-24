package knkproductions.booking_system.simulation;

public record SimulationStatus(
        boolean running,
        int users,
        long completed,
        long booked,
        long rejected,
        long failed,
        long gaveUp,
        long retries,
        int inFlight,
        long requestsPerSecond,
        long avgLatencyMs,
        long p95LatencyMs) {

    static SimulationStatus idle() {
        return new SimulationStatus(false, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
    }
}
