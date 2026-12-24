package knkproductions.booking_system.booking;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class BookingService {

    private static final Logger log = LoggerFactory.getLogger(BookingService.class);

    private final Map<StrategyType, LockingStrategy> strategies;

    private final RedisSeatStock stock;

    public BookingService(List<LockingStrategy> strategies, RedisSeatStock stock) {
        this.stock = stock;
        this.strategies = strategies.stream()
                .collect(Collectors.toMap(LockingStrategy::type, Function.identity()));
    }

    public void prepare(Long eventId, StrategyType type) {
        if (type == StrategyType.REDIS) {
            stock.load(eventId);
        }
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
        List<Integer> seats = strategy.book(request.eventId(), request.qty());
        if (strategy.type() != StrategyType.REDIS) {
            stock.forget(request.eventId());
        }
        log.debug("Booked seats {} of event {} using {}", seats, request.eventId(), strategy.type());
        return new BookingResponse(seats);
    }
}
