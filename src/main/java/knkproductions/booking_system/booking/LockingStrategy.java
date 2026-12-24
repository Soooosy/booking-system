package knkproductions.booking_system.booking;

import java.util.List;

public interface LockingStrategy {

    StrategyType type();

    List<Integer> book(Long eventId, int qty);
}
