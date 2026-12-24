package knkproductions.booking_system.simulation;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import knkproductions.booking_system.event.EventService;
import knkproductions.booking_system.event.EventSummary;
import knkproductions.booking_system.event.SeatView;

@Component
public class LiveStream {

    private final EventService eventService;
    private final SimulationService simulationService;
    private final Map<SseEmitter, Long> subscribers = new ConcurrentHashMap<>();
    private final Map<Long, Board> lastBoards = new ConcurrentHashMap<>();
    private volatile SimulationStatus lastStatus;

    public LiveStream(EventService eventService, SimulationService simulationService) {
        this.eventService = eventService;
        this.simulationService = simulationService;
    }

    SseEmitter subscribe(Long eventId) {
        eventService.getSummary(eventId);
        SseEmitter emitter = new SseEmitter(0L);
        emitter.onCompletion(() -> subscribers.remove(emitter));
        emitter.onTimeout(() -> subscribers.remove(emitter));
        emitter.onError(error -> subscribers.remove(emitter));
        subscribers.put(emitter, eventId);
        lastBoards.remove(eventId);
        send(emitter, "metrics", simulationService.status());
        return emitter;
    }

    @Scheduled(fixedRate = 250)
    void publishMetrics() {
        SimulationStatus status = simulationService.status();
        if (status.equals(lastStatus)) {
            return;
        }
        lastStatus = status;
        subscribers.keySet().forEach(emitter -> send(emitter, "metrics", status));
    }

    @Scheduled(fixedDelay = 250)
    void publishBoards() {
        subscribers.values().stream().distinct().forEach(eventId -> {
            Board board = new Board(eventService.getSummary(eventId), eventService.getSeats(eventId));
            if (!board.equals(lastBoards.put(eventId, board))) {
                subscribers.forEach((emitter, subscribed) -> {
                    if (subscribed.equals(eventId)) {
                        send(emitter, "board", board);
                    }
                });
            }
        });
    }

    @EventListener(ContextClosedEvent.class)
    void closeStreams() {
        subscribers.keySet().forEach(SseEmitter::complete);
    }

    private void send(SseEmitter emitter, String name, Object data) {
        try {
            emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException e) {
            subscribers.remove(emitter);
        }
    }

    record Board(EventSummary summary, List<SeatView> seats) {
    }
}
