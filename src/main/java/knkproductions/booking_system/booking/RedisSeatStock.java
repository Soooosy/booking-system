package knkproductions.booking_system.booking;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.server.ResponseStatusException;

import knkproductions.booking_system.event.Event;
import knkproductions.booking_system.event.EventRepository;
import knkproductions.booking_system.event.EventReset;

@Component
public class RedisSeatStock {

    private static final Logger log = LoggerFactory.getLogger(RedisSeatStock.class);

    private static final long NOT_LOADED = -1;
    private static final long NOT_ENOUGH = -2;

    private static final RedisScript<Long> LOAD = new DefaultRedisScript<>("""
            if redis.call('exists', KEYS[1]) == 1 then
                return 0
            end
            redis.call('del', KEYS[2])
            for _, seat in ipairs(ARGV) do
                redis.call('rpush', KEYS[2], seat)
            end
            redis.call('set', KEYS[1], redis.call('incr', KEYS[3]))
            return 1
            """, Long.class);

    @SuppressWarnings("rawtypes")
    private static final RedisScript<List> CLAIM = new DefaultRedisScript<>("""
            local generation = redis.call('get', KEYS[1])
            if not generation then
                return {-1}
            end
            local free = redis.call('llen', KEYS[2])
            local wanted = tonumber(ARGV[1])
            if free < wanted then
                return {-2, free}
            end
            local result = {tonumber(generation)}
            for _, seat in ipairs(redis.call('lpop', KEYS[2], wanted)) do
                table.insert(result, tonumber(seat))
            end
            return result
            """, List.class);

    private static final RedisScript<Long> RELEASE = new DefaultRedisScript<>("""
            if redis.call('get', KEYS[1]) ~= ARGV[1] then
                return 0
            end
            for i = 2, #ARGV do
                redis.call('lpush', KEYS[2], ARGV[i])
            end
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;
    private final EventRepository events;
    private final BookingRepository bookings;

    public RedisSeatStock(StringRedisTemplate redis, EventRepository events, BookingRepository bookings) {
        this.redis = redis;
        this.events = events;
        this.bookings = bookings;
    }

    record Claim(long generation, List<Integer> seats) {
    }

    Claim claim(Long eventId, int qty) {
        List<?> result = execute(eventId, qty);
        if ((Long) result.getFirst() == NOT_LOADED) {
            load(eventId);
            result = execute(eventId, qty);
        }
        long first = (Long) result.getFirst();
        if (first == NOT_ENOUGH) {
            long free = (Long) result.get(1);
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    free == 0 ? "Sold out" : "Not enough seats: " + free + " left");
        }
        if (first == NOT_LOADED) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Seats changed, please try again");
        }
        return new Claim(first, result.stream().skip(1).map(seat -> Math.toIntExact((Long) seat)).toList());
    }

    void release(Long eventId, Claim claim) {
        Object[] args = Stream.concat(
                        Stream.of(Long.toString(claim.generation())),
                        claim.seats().reversed().stream().map(String::valueOf))
                .toArray();
        redis.execute(RELEASE, keys(eventId), args);
    }

    public void load(Long eventId) {
        Event event = events.findById(eventId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Event " + eventId + " not found"));
        Set<Integer> taken = bookings.countConfirmedPerSeat(eventId).stream()
                .map(SeatCount::seatNumber)
                .collect(Collectors.toSet());
        Object[] free = IntStream.rangeClosed(1, event.getCapacity())
                .filter(seat -> !taken.contains(seat))
                .limit(Math.max(0, event.getAvailable()))
                .mapToObj(String::valueOf)
                .toArray();
        if (redis.execute(LOAD, keys(eventId), free) == 1) {
            log.info("Loaded {} free seat(s) of event {} into Redis", free.length, eventId);
        }
    }

    void forget(Long eventId) {
        redis.delete(keys(eventId).getFirst());
    }

    @TransactionalEventListener
    void onReset(EventReset reset) {
        forget(reset.eventId());
    }

    private List<?> execute(Long eventId, int qty) {
        return redis.execute(CLAIM, keys(eventId), Integer.toString(qty));
    }

    private List<String> keys(Long eventId) {
        String prefix = "flashdrop:event:" + eventId + ":";
        return List.of(prefix + "ready", prefix + "free", prefix + "generation");
    }
}
