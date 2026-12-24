package knkproductions.booking_system.booking;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class BookingService {

    private final Map<StrategyType, LockingStrategy> strategies;

    public BookingService(List<LockingStrategy> strategies) {
        this.strategies = strategies.stream()
                .collect(Collectors.toMap(LockingStrategy::type, Function.identity()));
    }

    public boolean supports(StrategyType type) {
        return strategies.containsKey(type);
    }

    public BookingResponse book(BookingRequest request) {
        LockingStrategy strategy = strategies.get(request.strategy());
        if (strategy == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Strategy " + request.strategy() + " is not implemented yet");
        }
        return new BookingResponse(strategy.book(request.eventId(), request.qty()));
    }
}
