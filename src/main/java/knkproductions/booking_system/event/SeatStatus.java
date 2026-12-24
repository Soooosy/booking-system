package knkproductions.booking_system.event;

public enum SeatStatus {
    FREE,
    BOOKED,
    DOUBLE_BOOKED;

    static SeatStatus fromBookings(long bookings) {
        if (bookings == 0) {
            return FREE;
        }
        return bookings == 1 ? BOOKED : DOUBLE_BOOKED;
    }
}
