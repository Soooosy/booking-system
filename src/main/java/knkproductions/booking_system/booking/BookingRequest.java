package knkproductions.booking_system.booking;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record BookingRequest(@NotNull Long eventId, @Min(1) @Max(10) int qty, @NotNull StrategyType strategy) {
}
