package knkproductions.booking_system.booking;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    @Query("""
            select new knkproductions.booking_system.booking.SeatCount(b.seatNumber, count(b))
            from Booking b
            where b.eventId = :eventId and b.status = knkproductions.booking_system.booking.BookingStatus.CONFIRMED
            group by b.seatNumber
            """)
    List<SeatCount> countConfirmedPerSeat(Long eventId);

    long countByEventIdAndStatus(Long eventId, BookingStatus status);

    @Modifying
    @Query("delete from Booking b where b.eventId = :eventId")
    int deleteByEventId(Long eventId);
}
