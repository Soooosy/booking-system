package knkproductions.booking_system.event;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import knkproductions.booking_system.booking.BookingRepository;
import knkproductions.booking_system.booking.BookingStatus;
import knkproductions.booking_system.booking.SeatCount;

@Service
public class EventService {

    private static final Logger log = LoggerFactory.getLogger(EventService.class);

    private final EventRepository events;
    private final BookingRepository bookings;

    private final ApplicationEventPublisher publisher;

    public EventService(EventRepository events, BookingRepository bookings, ApplicationEventPublisher publisher) {
        this.publisher = publisher;
        this.events = events;
        this.bookings = bookings;
    }

    @Transactional(readOnly = true)
    public List<EventSummary> listEvents() {
        return events.findAll().stream().map(this::toSummary).toList();
    }

    @Transactional(readOnly = true)
    public EventSummary getSummary(Long eventId) {
        return toSummary(find(eventId));
    }

    @Transactional(readOnly = true)
    public List<SeatView> getSeats(Long eventId) {
        Event event = find(eventId);
        Map<Integer, Long> perSeat = bookings.countConfirmedPerSeat(eventId).stream()
                .collect(Collectors.toMap(SeatCount::seatNumber, SeatCount::bookings));
        return IntStream.rangeClosed(1, event.getCapacity())
                .mapToObj(number -> {
                    long count = perSeat.getOrDefault(number, 0L);
                    return new SeatView(number, SeatStatus.fromBookings(count), count);
                })
                .toList();
    }

    @Transactional
    public EventSummary reset(Long eventId, int capacity) {
        Event event = find(eventId);
        events.bumpVersion(eventId);
        bookings.deleteByEventId(eventId);
        event.reset(capacity);
        publisher.publishEvent(new EventReset(eventId));
        log.info("Event {} reset to {} seats", eventId, capacity);
        return toSummary(event);
    }

    private Event find(Long eventId) {
        return events.findById(eventId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Event " + eventId + " not found"));
    }

    private EventSummary toSummary(Event event) {
        long sold = bookings.countByEventIdAndStatus(event.getId(), BookingStatus.CONFIRMED);
        long oversold = Math.max(0, sold - event.getCapacity());
        return new EventSummary(event.getId(), event.getName(), event.getCapacity(), event.getAvailable(), sold, oversold);
    }
}
