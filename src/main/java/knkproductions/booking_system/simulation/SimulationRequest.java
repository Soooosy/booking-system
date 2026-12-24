package knkproductions.booking_system.simulation;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import knkproductions.booking_system.booking.StrategyType;

public record SimulationRequest(
        @NotNull Long eventId,
        @Min(1) @Max(2000) int users,
        @Min(1) @Max(10) int qty,
        @NotNull StrategyType strategy,
        @Min(0) @Max(30) int spreadSeconds) {
}
