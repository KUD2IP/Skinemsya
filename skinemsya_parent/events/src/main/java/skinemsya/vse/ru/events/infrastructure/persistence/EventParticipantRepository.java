package skinemsya.vse.ru.events.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EventParticipantRepository extends JpaRepository<EventParticipantEntity, Long> {

    List<EventParticipantEntity> findByEventId(long eventId);

    long countByEventId(long eventId);

    long countByEventIdAndSelectionCompletedAtIsNotNull(long eventId);

    Optional<EventParticipantEntity> findByEventIdAndUserId(long eventId, long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select participant from EventParticipantEntity participant where participant.eventId = :eventId and participant.userId = :userId")
    Optional<EventParticipantEntity> findByEventIdAndUserIdForUpdate(
            @Param("eventId") long eventId, @Param("userId") long userId);

    boolean existsByEventIdAndUserId(long eventId, long userId);

    void deleteByEventIdAndUserId(long eventId, long userId);
}
