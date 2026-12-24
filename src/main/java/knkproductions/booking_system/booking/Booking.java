package knkproductions.booking_system.booking;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "bookings")
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", nullable = false)
    private Long eventId;

    @Column(name = "seat_number", nullable = false)
    private int seatNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BookingStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StrategyType strategy;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    protected Booking() {
    }

    public Booking(Long eventId, int seatNumber, BookingStatus status, StrategyType strategy) {
        this.eventId = eventId;
        this.seatNumber = seatNumber;
        this.status = status;
        this.strategy = strategy;
    }

    public Long getId() {
        return id;
    }

    public Long getEventId() {
        return eventId;
    }

    public int getSeatNumber() {
        return seatNumber;
    }

    public BookingStatus getStatus() {
        return status;
    }

    public StrategyType getStrategy() {
        return strategy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
