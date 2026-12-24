package knkproductions.booking_system.simulation;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.LongSupplier;

class RunMetrics {

    private final int users;
    private final LongAdder booked = new LongAdder();
    private final LongAdder rejected = new LongAdder();
    private final LongAdder failed = new LongAdder();
    private final LongAdder gaveUp = new LongAdder();
    private final LongSupplier retrySource;
    private final AtomicInteger inFlight = new AtomicInteger();
    private final Queue<Long> latencies = new ConcurrentLinkedQueue<>();

    private volatile long startedAt = System.nanoTime();
    private volatile long finishedAt;
    private volatile long retriesBefore;
    private volatile long retriesAtFinish;
    private volatile boolean running = true;

    RunMetrics(int users, LongSupplier retrySource) {
        this.users = users;
        this.retrySource = retrySource;
        this.retriesBefore = retrySource.getAsLong();
    }

    void begin() {
        startedAt = System.nanoTime();
        retriesBefore = retrySource.getAsLong();
    }

    void requestStarted() {
        inFlight.incrementAndGet();
    }

    void requestFinished(int status, long nanos) {
        inFlight.decrementAndGet();
        latencies.add(nanos);
        switch (status) {
            case 201 -> booked.increment();
            case 409 -> rejected.increment();
            case 503 -> gaveUp.increment();
            default -> failed.increment();
        }
    }

    void finish() {
        finishedAt = System.nanoTime();
        retriesAtFinish = retrySource.getAsLong();
        running = false;
    }

    boolean isRunning() {
        return running;
    }

    SimulationStatus snapshot() {
        boolean stillRunning = running;
        long elapsed = (stillRunning ? System.nanoTime() : finishedAt) - startedAt;
        long[] sorted = latencies.stream().mapToLong(Long::longValue).sorted().toArray();
        long total = 0;
        for (long latency : sorted) {
            total += latency;
        }
        int count = sorted.length;
        long average = count == 0 ? 0 : total / count / 1_000_000;
        long p95 = count == 0 ? 0 : sorted[(int) Math.ceil(count * 0.95) - 1] / 1_000_000;
        long perSecond = elapsed <= 0 ? 0 : Math.round(count * 1_000_000_000.0 / elapsed);
        long retries = (stillRunning ? retrySource.getAsLong() : retriesAtFinish) - retriesBefore;
        return new SimulationStatus(stillRunning, users, count, booked.sum(), rejected.sum(), failed.sum(),
                gaveUp.sum(), retries,
                inFlight.get(), perSecond, average, p95);
    }
}
