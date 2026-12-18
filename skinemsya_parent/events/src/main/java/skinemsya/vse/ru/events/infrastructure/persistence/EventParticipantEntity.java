package skinemsya.vse.ru.events.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "event_participants")
public class EventParticipantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", nullable = false)
    private Long eventId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "covered_by_reserve", nullable = false)
    private boolean coveredByReserve;

    @Column(name = "selection_completed_at")
    private Instant selectionCompletedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getEventId() {
        return eventId;
    }

    public void setEventId(Long eventId) {
        this.eventId = eventId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public boolean isCoveredByReserve() {
        return coveredByReserve;
    }

    public void setCoveredByReserve(boolean coveredByReserve) {
        this.coveredByReserve = coveredByReserve;
    }

    public Instant getSelectionCompletedAt() {
        return selectionCompletedAt;
    }

    public void setSelectionCompletedAt(Instant selectionCompletedAt) {
        this.selectionCompletedAt = selectionCompletedAt;
    }
}
