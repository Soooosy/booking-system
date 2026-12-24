package knkproductions.booking_system.booking;

import java.time.Duration;
import java.util.List;
import java.util.stream.IntStream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import knkproductions.booking_system.event.Event;
import knkproductions.booking_system.event.EventRepository;

@Component
public class NoLockStrategy implements LockingStrategy {

    private final EventRepository events;
    private final BookingRepository bookings;
    private final Duration gap;

    public NoLockStrategy(EventRepository events, BookingRepository bookings,
            @Value("${booking.no-lock.gap:10ms}") Duration gap) {
        this.events = events;
        this.bookings = bookings;
        this.gap = gap;
    }

    @Override
    public StrategyType type() {
        return StrategyType.NONE;
    }

    @Override
    @Transactional
    public List<Integer> book(Long eventId, int qty) {
        Event event = events.findById(eventId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Event " + eventId + " not found"));
        if (event.getAvailable() < qty) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Sold out: " + event.getAvailable() + " seat(s) left");
        }
        int firstSeat = event.getCapacity() - event.getAvailable() + 1;
        pause();
        event.take(qty);
        List<Integer> seats = IntStream.range(firstSeat, firstSeat + qty).boxed().toList();
        seats.forEach(seat -> bookings.save(new Booking(eventId, seat, BookingStatus.CONFIRMED, type())));
        return seats;
    }

    private void pause() {
        try {
            Thread.sleep(gap);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while booking", e);
        }
    }
}
