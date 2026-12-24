package knkproductions.booking_system.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import knkproductions.booking_system.TestcontainersConfiguration;
import knkproductions.booking_system.event.EventRepository;
import knkproductions.booking_system.event.EventService;

@SpringBootTest(properties = "booking.gap=200ms")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class BookingControllerTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    EventRepository events;

    @Autowired
    EventService eventService;

    Long eventId;

    @BeforeEach
    void resetEvent() {
        eventId = events.findAll().getFirst().getId();
        eventService.reset(eventId, 3);
    }

    @Test
    void bookingsTakeSeatsInOrder() {
        assertThat(buy(1, "NONE"))
                .hasStatus(HttpStatus.CREATED)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {"seats": [1]}
                        """);

        assertThat(buy(2, "NONE"))
                .hasStatus(HttpStatus.CREATED)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {"seats": [2, 3]}
                        """);

        assertThat(eventService.getSummary(eventId))
                .satisfies(summary -> {
                    assertThat(summary.available()).isZero();
                    assertThat(summary.sold()).isEqualTo(3);
                    assertThat(summary.oversold()).isZero();
                });
    }

    @Test
    void refusesMoreSeatsThanAreLeft() {
        assertThat(buy(4, "NONE"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {"detail": "Not enough seats: 3 left"}
                        """);

        assertThat(eventService.getSummary(eventId).sold()).isZero();
    }

    @Test
    void rejectsInvalidQuantityAndMissingStrategies() {
        assertThat(buy(0, "NONE")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(buy(1, "UNKNOWN")).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void redisSkipsSeatsAlreadyTakenByAnotherStrategy() {
        assertThat(buy(1, "REDIS")).bodyJson().isLenientlyEqualTo("""
                {"seats": [1]}
                """);
        assertThat(buy(1, "PESSIMISTIC")).bodyJson().isLenientlyEqualTo("""
                {"seats": [2]}
                """);
        assertThat(buy(1, "REDIS")).bodyJson().isLenientlyEqualTo("""
                {"seats": [3]}
                """);
        assertThat(buy(1, "REDIS")).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void concurrentBookingsWithoutLockingGetTheSameSeat() {
        eventService.reset(eventId, 1);

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = CompletableFuture.supplyAsync(() -> buy(1, "NONE"), executor);
            var second = CompletableFuture.supplyAsync(() -> buy(1, "NONE"), executor);

            assertThat(first.join()).hasStatus(HttpStatus.CREATED);
            assertThat(second.join()).hasStatus(HttpStatus.CREATED);
        }

        assertThat(eventService.getSummary(eventId).oversold()).isEqualTo(1);
        assertThat(eventService.getSeats(eventId).getFirst().bookings()).isEqualTo(2);
    }

    private MvcTestResult buy(int qty, String strategy) {
        return mvc.post().uri("/api/bookings")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"eventId": %d, "qty": %d, "strategy": "%s"}
                        """.formatted(eventId, qty, strategy))
                .exchange();
    }
}
