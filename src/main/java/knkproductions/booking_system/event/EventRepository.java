package knkproductions.booking_system.event;

import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface EventRepository extends JpaRepository<Event, Long> {

    @Modifying
    @Query("""
            update Event e set e.available = e.available - :qty, e.version = e.version + 1
            where e.id = :id and e.version = :version
            """)
    int takeSeatsIfUnchanged(Long id, int qty, long version);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Event e where e.id = :id")
    Optional<Event> findAndLock(Long id);

    @Modifying
    @Query("update Event e set e.available = e.available - :qty, e.version = e.version + 1 where e.id = :id")
    int takeSeats(Long id, int qty);

    @Modifying
    @Query("update Event e set e.version = e.version + 1 where e.id = :id")
    int bumpVersion(Long id);
}
