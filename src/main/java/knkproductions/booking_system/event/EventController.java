package knkproductions.booking_system.event;

import java.util.List;

import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/events")
public class EventController {

    private final EventService eventService;

    public EventController(EventService eventService) {
        this.eventService = eventService;
    }

    @GetMapping
    public List<EventSummary> list() {
        return eventService.listEvents();
    }

    @GetMapping("/{id}")
    public EventSummary get(@PathVariable Long id) {
        return eventService.getSummary(id);
    }

    @GetMapping("/{id}/seats")
    public List<SeatView> seats(@PathVariable Long id) {
        return eventService.getSeats(id);
    }

    @PostMapping("/{id}/reset")
    public EventSummary reset(@PathVariable Long id, @Valid @RequestBody ResetRequest request) {
        return eventService.reset(id, request.capacity());
    }
}
