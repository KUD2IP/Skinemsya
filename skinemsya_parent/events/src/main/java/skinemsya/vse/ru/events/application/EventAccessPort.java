package skinemsya.vse.ru.events.application;

import java.util.List;
import skinemsya.vse.ru.events.domain.Event;
import skinemsya.vse.ru.events.domain.EventStatus;

public interface EventAccessPort {

    long getEventGroupId(long eventId);

    String inviteCode(long eventId);

    long getPayerId(long eventId);

    boolean isComposite(long eventId);

    boolean payersRequisitesReady(long eventId);

    EventStatus getStatus(long eventId);

    void requireParticipant(long eventId, long userId);

    long countParticipants(long eventId);

    int getExpectedParticipantCount(long eventId);

    boolean isParticipant(long eventId, long userId);

    List<Long> getParticipantUserIds(long eventId);

    boolean isSelectionCompleted(long eventId, long userId);

    boolean isSelectionCompletedForUpdate(long eventId, long userId);

    boolean isCoveredByReserve(long eventId, long userId);

    void markCalculated(long eventId);

    Event closeByPayer(long eventId, long payerId);

    void markSelectionCompleted(long eventId, long userId);

    void clearSelectionCompleted(long eventId, long userId);

    boolean allSelectionsCompleted(long eventId);

    List<Long> getSelectionCompletedParticipantUserIds(long eventId);

    List<Long> getIncompleteSelectionParticipantUserIds(long eventId);

    void revertCalculatedToDistribution(long eventId);

    Event sendToDistribution(long eventId, long requesterId);
}
