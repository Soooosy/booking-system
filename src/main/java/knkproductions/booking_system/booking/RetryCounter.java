package knkproductions.booking_system.booking;

import java.util.concurrent.atomic.LongAdder;

import org.springframework.stereotype.Component;

@Component
public class RetryCounter {

    private final LongAdder retries = new LongAdder();

    void increment() {
        retries.increment();
    }

    public long total() {
        return retries.sum();
    }
}
