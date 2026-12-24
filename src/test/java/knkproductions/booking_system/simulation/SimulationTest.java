package knkproductions.booking_system.simulation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.web.server.ResponseStatusException;

import knkproductions.booking_system.TestcontainersConfiguration;
import knkproductions.booking_system.booking.StrategyType;
import knkproductions.booking_system.event.EventService;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "booking.gap=20ms")
@Import(TestcontainersConfiguration.class)
class SimulationTest {

    @Autowired
    SimulationService simulations;

    @Autowired
    EventService events;

    @LocalServerPort
    int port;

    @Test
    void stressTestWithoutLockingOversells() throws InterruptedException {
        Long eventId = events.listEvents().getFirst().id();
        events.reset(eventId, 10);
        SimulationRequest request = new SimulationRequest(eventId, 300, 1, StrategyType.NONE, 0);

        simulations.start(request);
        assertThatThrownBy(() -> simulations.start(request)).isInstanceOf(ResponseStatusException.class);
        long deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
        while (simulations.status().running() && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }

        SimulationStatus status = simulations.status();
        assertThat(status.running()).isFalse();
        assertThat(status.completed()).isEqualTo(300);
        assertThat(status.failed()).isZero();
        assertThat(status.booked()).isGreaterThan(10);
        assertThat(status.booked() + status.rejected()).isEqualTo(300);
        assertThat(events.getSummary(eventId).sold()).isEqualTo(status.booked());
    }

    @Test
    void stressTestWithOptimisticLockingNeverOversells() throws InterruptedException {
        Long eventId = events.listEvents().getFirst().id();
        events.reset(eventId, 10);

        simulations.start(new SimulationRequest(eventId, 300, 1, StrategyType.OPTIMISTIC, 0));
        long deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
        while (simulations.status().running() && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }

        SimulationStatus status = simulations.status();
        assertThat(status.running()).isFalse();
        assertThat(status.failed()).isZero();
        assertThat(status.retries()).isPositive();
        assertThat(status.booked()).isBetween(1L, 10L);
        assertThat(status.booked() + status.rejected() + status.gaveUp()).isEqualTo(300);
        assertThat(events.getSummary(eventId).sold()).isEqualTo(status.booked());
        assertThat(events.getSummary(eventId).available()).isEqualTo(10 - (int) status.booked());
        assertThat(events.getSeats(eventId)).allSatisfy(seat -> assertThat(seat.bookings()).isLessThanOrEqualTo(1));
    }

    @Test
    void stressTestWithPessimisticLockingSellsEverySeatOnce() throws InterruptedException {
        Long eventId = events.listEvents().getFirst().id();
        events.reset(eventId, 10);

        simulations.start(new SimulationRequest(eventId, 300, 1, StrategyType.PESSIMISTIC, 0));
        long deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
        while (simulations.status().running() && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }

        SimulationStatus status = simulations.status();
        assertThat(status.running()).isFalse();
        assertThat(status.failed()).isZero();
        assertThat(status.retries()).isZero();
        assertThat(status.booked()).isEqualTo(10);
        assertThat(status.rejected()).isEqualTo(290);
        assertThat(events.getSummary(eventId).available()).isZero();
        assertThat(events.getSeats(eventId)).allSatisfy(seat -> assertThat(seat.bookings()).isEqualTo(1));
    }

    @Test
    void stressTestWithRedisSellsEverySeatOnce() throws InterruptedException {
        Long eventId = events.listEvents().getFirst().id();
        events.reset(eventId, 10);

        simulations.start(new SimulationRequest(eventId, 300, 1, StrategyType.REDIS, 0));
        long deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
        while (simulations.status().running() && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }

        SimulationStatus status = simulations.status();
        assertThat(status.failed()).isZero();
        assertThat(status.booked()).isEqualTo(10);
        assertThat(status.rejected()).isEqualTo(290);
        assertThat(events.getSummary(eventId).available()).isZero();
        assertThat(events.getSeats(eventId)).allSatisfy(seat -> assertThat(seat.bookings()).isEqualTo(1));
    }

    @Test
    void streamSendsMetricsAndBoard() throws IOException, InterruptedException {
        Long eventId = events.listEvents().getFirst().id();
        URI uri = URI.create("http://localhost:" + port + "/api/stream?eventId=" + eventId);

        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpResponse<InputStream> response = client.send(HttpRequest.newBuilder(uri).build(),
                    HttpResponse.BodyHandlers.ofInputStream());
            try (var reader = new BufferedReader(
                    new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
                assertThat(reader.lines().filter(line -> line.startsWith("event:")).limit(2))
                        .containsExactlyInAnyOrder("event:metrics", "event:board");
            }
        }
    }
}
