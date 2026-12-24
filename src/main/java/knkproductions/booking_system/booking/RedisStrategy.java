package knkproductions.booking_system.booking;

import java.time.Duration;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import knkproductions.booking_system.event.EventRepository;

@Component
public class RedisStrategy implements LockingStrategy {

    private static final Logger log = LoggerFactory.getLogger(RedisStrategy.class);

    private final RedisSeatStock stock;
    private final EventRepository events;
    private final BookingRepository bookings;
    private final TransactionTemplate transaction;
    private final Duration gap;

    public RedisStrategy(RedisSeatStock stock, EventRepository events, BookingRepository bookings,
            PlatformTransactionManager transactionManager, @Value("${booking.gap:10ms}") Duration gap) {
        this.stock = stock;
        this.events = events;
        this.bookings = bookings;
        this.transaction = new TransactionTemplate(transactionManager);
        this.gap = gap;
    }

    @Override
    public StrategyType type() {
        return StrategyType.REDIS;
    }

    @Override
    public List<Integer> book(Long eventId, int qty) {
        RedisSeatStock.Claim claim = stock.claim(eventId, qty);
        try {
            transaction.executeWithoutResult(status -> save(eventId, claim.seats()));
        } catch (RuntimeException e) {
            log.warn("Saving seats {} of event {} failed, releasing them in Redis", claim.seats(), eventId, e);
            stock.release(eventId, claim);
            throw e;
        }
        return claim.seats();
    }

    private void save(Long eventId, List<Integer> seats) {
        seats.forEach(seat -> bookings.save(new Booking(eventId, seat, BookingStatus.CONFIRMED, type())));
        Pause.of(gap);
        events.takeSeats(eventId, seats.size());
    }
}
