package knkproductions.booking_system.event;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface EventRepository extends JpaRepository<Event, Long> {

    @Modifying
    @Query("""
            update Event e set e.available = e.available - :qty, e.version = e.version + 1
            where e.id = :id and e.version = :version
            """)
    int takeSeatsIfUnchanged(Long id, int qty, long version);

    @Modifying
    @Query("update Event e set e.version = e.version + 1 where e.id = :id")
    int bumpVersion(Long id);
}
