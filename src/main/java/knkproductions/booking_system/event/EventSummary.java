package knkproductions.booking_system.event;

public record EventSummary(Long id, String name, int capacity, int available, long sold, long oversold) {
}
