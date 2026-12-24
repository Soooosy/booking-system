package knkproductions.booking_system.simulation;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.json.JsonMapper;

import knkproductions.booking_system.booking.BookingRequest;
import knkproductions.booking_system.booking.BookingService;
import knkproductions.booking_system.booking.RetryCounter;
import knkproductions.booking_system.event.EventService;

@Service
public class SimulationService {

    private static final Logger log = LoggerFactory.getLogger(SimulationService.class);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(60);

    private final EventService eventService;
    private final BookingService bookingService;
    private final RetryCounter retries;
    private final JsonMapper json;
    private final Environment environment;
    private final AtomicReference<RunMetrics> current = new AtomicReference<>();

    public SimulationService(EventService eventService, BookingService bookingService,
            RetryCounter retries, JsonMapper json, Environment environment) {
        this.eventService = eventService;
        this.bookingService = bookingService;
        this.retries = retries;
        this.json = json;
        this.environment = environment;
    }

    public SimulationStatus start(SimulationRequest request) {
        if (!bookingService.supports(request.strategy())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Strategy " + request.strategy() + " is not implemented yet");
        }
        RunMetrics previous = current.get();
        RunMetrics next = new RunMetrics(request.users(), retries::total);
        if ((previous != null && previous.isRunning()) || !current.compareAndSet(previous, next)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A simulation is already running");
        }
        try {
            eventService.reset(request.eventId(), eventService.getSummary(request.eventId()).capacity());
            bookingService.prepare(request.eventId(), request.strategy());
        } catch (RuntimeException e) {
            next.finish();
            throw e;
        }
        next.begin();
        log.atInfo()
                .addKeyValue("strategy", request.strategy())
                .addKeyValue("users", request.users())
                .log("Simulation started: strategy={} users={} qty={} spreadSeconds={}",
                        request.strategy(), request.users(), request.qty(), request.spreadSeconds());
        Thread.ofVirtual().name("simulation").start(() -> run(request, next));
        return next.snapshot();
    }

    public SimulationStatus status() {
        RunMetrics metrics = current.get();
        return metrics == null ? SimulationStatus.idle() : metrics.snapshot();
    }

    private void run(SimulationRequest request, RunMetrics metrics) {
        try (HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()) {
            HttpRequest booking = bookingCall(request);
            CountDownLatch startGate = new CountDownLatch(1);
            try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                for (int user = 0; user < request.users(); user++) {
                    long arrival = request.spreadSeconds() * 1000L * user / request.users();
                    executor.submit(() -> {
                        startGate.await();
                        Thread.sleep(arrival);
                        send(client, booking, metrics);
                        return null;
                    });
                }
                startGate.countDown();
            }
        } catch (RuntimeException e) {
            log.error("Simulation failed", e);
        } finally {
            metrics.finish();
            logSummary(request, metrics.snapshot());
        }
    }

    private void logSummary(SimulationRequest request, SimulationStatus status) {
        long oversold = eventService.getSummary(request.eventId()).oversold();
        log.atLevel(oversold > 0 || status.failed() > 0 ? Level.WARN : Level.INFO)
                .addKeyValue("strategy", request.strategy())
                .addKeyValue("oversold", oversold)
                .log("Simulation finished: strategy={} booked={} rejected={} gaveUp={} failed={} retries={} "
                        + "oversold={} requestsPerSecond={} p95Ms={}",
                        request.strategy(), status.booked(), status.rejected(), status.gaveUp(), status.failed(),
                        status.retries(), oversold, status.requestsPerSecond(), status.p95LatencyMs());
    }

    private HttpRequest bookingCall(SimulationRequest request) {
        String port = environment.getRequiredProperty("local.server.port");
        String body = json.writeValueAsString(
                new BookingRequest(request.eventId(), request.qty(), request.strategy()));
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/bookings"))
                .header("Content-Type", "application/json")
                .timeout(REQUEST_TIMEOUT)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
    }

    private void send(HttpClient client, HttpRequest booking, RunMetrics metrics) throws InterruptedException {
        metrics.requestStarted();
        long sentAt = System.nanoTime();
        int status = 0;
        try {
            status = client.send(booking, HttpResponse.BodyHandlers.discarding()).statusCode();
        } catch (IOException e) {
            log.debug("Simulated request failed", e);
        } finally {
            metrics.requestFinished(status, System.nanoTime() - sentAt);
        }
    }
}
