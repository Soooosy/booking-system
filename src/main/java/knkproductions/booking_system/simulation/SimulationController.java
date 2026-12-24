package knkproductions.booking_system.simulation;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api")
public class SimulationController {

    private final SimulationService simulationService;
    private final LiveStream liveStream;

    public SimulationController(SimulationService simulationService, LiveStream liveStream) {
        this.simulationService = simulationService;
        this.liveStream = liveStream;
    }

    @PostMapping("/simulations")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public SimulationStatus start(@Valid @RequestBody SimulationRequest request) {
        return simulationService.start(request);
    }

    @GetMapping("/simulations/current")
    public SimulationStatus current() {
        return simulationService.status();
    }

    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestParam Long eventId) {
        return liveStream.subscribe(eventId);
    }
}
