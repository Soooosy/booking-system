package knkproductions.booking_system.event;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record ResetRequest(@Min(1) @Max(1000) int capacity) {
}
