package knkproductions.booking_system.event;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import knkproductions.booking_system.TestcontainersConfiguration;
import knkproductions.booking_system.booking.Booking;
import knkproductions.booking_system.booking.BookingRepository;
import knkproductions.booking_system.booking.BookingStatus;
import knkproductions.booking_system.booking.StrategyType;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class EventControllerTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    EventRepository events;

    @Autowired
    BookingRepository bookings;

    Long eventId;

    @BeforeEach
    void resetEvent() {
        eventId = events.findAll().getFirst().getId();
        reset(50);
    }

    @Test
    void seededEventStartsWithAllSeatsFree() {
        assertThat(mvc.get().uri("/api/events/{id}", eventId))
                .hasStatusOk()
                .bodyJson()
                .isLenientlyEqualTo("""
                        {"name": "FlashDrop Live", "capacity": 50, "available": 50, "sold": 0, "oversold": 0}
                        """);

        assertThat(mvc.get().uri("/api/events/{id}/seats", eventId))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$[*].status")
                .asArray()
                .hasSize(50)
                .containsOnly("FREE");
    }

    @Test
    void twoConfirmedBookingsOnOneSeatShowAsDoubleBookedAndOversold() {
        reset(2);
        bookings.save(confirmed(1));
        bookings.save(confirmed(2));
        bookings.save(confirmed(2));
        bookings.save(new Booking(eventId, 1, BookingStatus.FAILED, StrategyType.NONE));

        assertThat(mvc.get().uri("/api/events/{id}/seats", eventId))
                .hasStatusOk()
                .bodyJson()
                .isLenientlyEqualTo("""
                        [
                          {"number": 1, "status": "BOOKED", "bookings": 1},
                          {"number": 2, "status": "DOUBLE_BOOKED", "bookings": 2}
                        ]
                        """);

        assertThat(mvc.get().uri("/api/events/{id}", eventId))
                .bodyJson()
                .isLenientlyEqualTo("""
                        {"capacity": 2, "sold": 3, "oversold": 1}
                        """);
    }

    @Test
    void resetDeletesBookingsAndChangesCapacity() {
        bookings.save(confirmed(1));

        assertThat(mvc.post().uri("/api/events/{id}/reset", eventId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"capacity\": 100}"))
                .hasStatusOk()
                .bodyJson()
                .isLenientlyEqualTo("""
                        {"capacity": 100, "available": 100, "sold": 0, "oversold": 0}
                        """);

        assertThat(bookings.countByEventIdAndStatus(eventId, BookingStatus.CONFIRMED)).isZero();
        assertThat(mvc.get().uri("/api/events/{id}/seats", eventId))
                .bodyJson()
                .extractingPath("$")
                .asArray()
                .hasSize(100);
    }

    @Test
    void resetRejectsInvalidCapacity() {
        assertThat(mvc.post().uri("/api/events/{id}/reset", eventId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"capacity\": 0}"))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void unknownEventIsNotFound() {
        assertThat(mvc.get().uri("/api/events/{id}", 999_999))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    private void reset(int capacity) {
        assertThat(mvc.post().uri("/api/events/{id}/reset", eventId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"capacity\": " + capacity + "}"))
                .hasStatusOk();
    }

    private Booking confirmed(int seat) {
        return new Booking(eventId, seat, BookingStatus.CONFIRMED, StrategyType.NONE);
    }
}
