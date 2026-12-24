package knkproductions.booking_system.booking;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.IntStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import knkproductions.booking_system.event.Event;
import knkproductions.booking_system.event.EventRepository;

@Component
public class OptimisticLockStrategy implements LockingStrategy {

    private static final Logger log = LoggerFactory.getLogger(OptimisticLockStrategy.class);

    private static final long BASE_BACKOFF_MS = 5;
    private static final long MAX_BACKOFF_MS = 100;

    private final EventRepository events;
    private final BookingRepository bookings;
    private final TransactionTemplate transaction;
    private final RetryCounter retries;
    private final Duration gap;
    private final int maxAttempts;

    public OptimisticLockStrategy(EventRepository events, BookingRepository bookings,
            PlatformTransactionManager transactionManager, RetryCounter retries,
            @Value("${booking.gap:10ms}") Duration gap,
            @Value("${booking.optimistic.max-attempts:10}") int maxAttempts) {
        this.events = events;
        this.bookings = bookings;
        this.transaction = new TransactionTemplate(transactionManager);
        this.retries = retries;
        this.gap = gap;
        this.maxAttempts = maxAttempts;
    }

    @Override
    public StrategyType type() {
        return StrategyType.OPTIMISTIC;
    }

    @Override
    public List<Integer> book(Long eventId, int qty) {
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            List<Integer> seats = transaction.execute(status -> tryBook(eventId, qty));
            if (!seats.isEmpty()) {
                return seats;
            }
            if (attempt < maxAttempts) {
                retries.increment();
                log.debug("Version conflict on event {}, retrying after attempt {}", eventId, attempt);
                backOff(attempt);
            }
        }
        log.warn("Gave up booking {} seat(s) of event {} after {} attempts", qty, eventId, maxAttempts);
        throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Too many people are booking at once, please try again");
    }

    private List<Integer> tryBook(Long eventId, int qty) {
        Event event = events.findById(eventId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Event " + eventId + " not found"));
        if (event.getAvailable() < qty) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    event.getAvailable() == 0 ? "Sold out" : "Not enough seats: " + event.getAvailable() + " left");
        }
        int firstSeat = event.getCapacity() - event.getAvailable() + 1;
        Pause.of(gap);
        if (events.takeSeatsIfUnchanged(eventId, qty, event.getVersion()) == 0) {
            return List.of();
        }
        List<Integer> seats = IntStream.range(firstSeat, firstSeat + qty).boxed().toList();
        seats.forEach(seat -> bookings.save(new Booking(eventId, seat, BookingStatus.CONFIRMED, type())));
        return seats;
    }

    private void backOff(int attempt) {
        long ceiling = Math.min(MAX_BACKOFF_MS, BASE_BACKOFF_MS << Math.min(attempt, 10));
        Pause.of(Duration.ofMillis(ThreadLocalRandom.current().nextLong(1, ceiling + 1)));
    }
}
