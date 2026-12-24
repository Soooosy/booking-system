package knkproductions.booking_system.event;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "events")
public class Event {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private int capacity;

    @Column(nullable = false)
    private int available;

    @Column(nullable = false, insertable = false, updatable = false)
    private long version;

    protected Event() {
    }

    public Event(String name, int capacity) {
        this.name = name;
        this.capacity = capacity;
        this.available = capacity;
    }

    public void reset(int capacity) {
        this.capacity = capacity;
        this.available = capacity;
    }

    public void take(int qty) {
        this.available -= qty;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public int getCapacity() {
        return capacity;
    }

    public long getVersion() {
        return version;
    }

    public int getAvailable() {
        return available;
    }
}
