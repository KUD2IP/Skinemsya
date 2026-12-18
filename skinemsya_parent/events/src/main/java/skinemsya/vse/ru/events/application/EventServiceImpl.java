package skinemsya.vse.ru.events.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import skinemsya.vse.ru.common.api.PageRequest;
import skinemsya.vse.ru.common.api.PageResult;
import skinemsya.vse.ru.common.domain.DomainException;
import skinemsya.vse.ru.common.domain.ErrorCode;
import skinemsya.vse.ru.common.event.EventCompleted;
import skinemsya.vse.ru.common.event.EventParticipantsChanged;
import skinemsya.vse.ru.common.event.EventSentToDistribution;
import skinemsya.vse.ru.common.invite.InviteCodes;
import skinemsya.vse.ru.events.domain.Event;
import skinemsya.vse.ru.events.domain.EventStatus;
import skinemsya.vse.ru.events.domain.exception.EventCannotChangeCapacityException;
import skinemsya.vse.ru.events.domain.exception.EventCannotJoinException;
import skinemsya.vse.ru.events.domain.exception.EventCannotLeaveException;
import skinemsya.vse.ru.events.domain.exception.EventCannotRemoveParticipantException;
import skinemsya.vse.ru.events.domain.exception.EventCannotRevertToDraftException;
import skinemsya.vse.ru.events.domain.exception.EventCloseAccessRequiredException;
import skinemsya.vse.ru.events.domain.exception.EventDeleteAccessRequiredException;
import skinemsya.vse.ru.events.domain.exception.EventDistributionAccessRequiredException;
import skinemsya.vse.ru.events.domain.exception.EventExpectedParticipantCountException;
import skinemsya.vse.ru.events.domain.exception.EventFullException;
import skinemsya.vse.ru.events.domain.exception.EventNameRequiredException;
import skinemsya.vse.ru.events.domain.exception.EventNameTooLongException;
import skinemsya.vse.ru.events.domain.exception.EventNotCalculatedException;
import skinemsya.vse.ru.events.domain.exception.EventNotDraftException;
import skinemsya.vse.ru.events.domain.exception.EventNotFoundException;
import skinemsya.vse.ru.events.domain.exception.EventNotInDistributionException;
import skinemsya.vse.ru.events.domain.exception.EventNotParticipantException;
import skinemsya.vse.ru.events.domain.exception.EventRevertAccessRequiredException;
import skinemsya.vse.ru.events.domain.exception.EventUserNotFoundException;
import skinemsya.vse.ru.events.domain.exception.PayerNotGroupMemberException;
import skinemsya.vse.ru.events.domain.exception.PaymentDetailsMissingException;
import skinemsya.vse.ru.events.infrastructure.mapper.EventMapper;
import skinemsya.vse.ru.events.infrastructure.persistence.EventEntity;
import skinemsya.vse.ru.events.infrastructure.persistence.EventParticipantEntity;
import skinemsya.vse.ru.events.infrastructure.persistence.EventParticipantRepository;
import skinemsya.vse.ru.events.infrastructure.persistence.EventRepository;
import skinemsya.vse.ru.groups.application.GroupAccessService;
import skinemsya.vse.ru.groups.application.GroupDeletionGuard;
import skinemsya.vse.ru.groups.application.GroupMemberEventCleanup;
import skinemsya.vse.ru.groups.domain.exception.GroupMemberAccessRequiredException;
import skinemsya.vse.ru.groups.domain.exception.GroupMemberHasOpenDebtsException;
import skinemsya.vse.ru.groups.domain.exception.GroupMemberIsEventPayerException;
import skinemsya.vse.ru.groups.domain.exception.GroupOwnerAccessRequiredException;
import skinemsya.vse.ru.users.application.UserService;
import skinemsya.vse.ru.users.domain.PayoutRequisites;

@Service
@Transactional
public class EventServiceImpl implements EventService, EventAccessPort, GroupDeletionGuard, GroupMemberEventCleanup {

    private final EventRepository eventRepository;
    private final EventParticipantRepository eventParticipantRepository;
    private final EventMapper eventMapper;
    private final GroupAccessService groupAccessService;
    private final UserService userService;
    private final ApplicationEventPublisher eventPublisher;
    private final DistributionReadinessPort distributionReadinessPort;
    private final EventCloseReadinessPort eventCloseReadinessPort;
    private final EventDebtLockPort eventDebtLockPort;
    private final EventSelectionCleanupPort eventSelectionCleanupPort;
    private final EventDebtCleanupPort eventDebtCleanupPort;

    public EventServiceImpl(
            EventRepository eventRepository,
            EventParticipantRepository eventParticipantRepository,
            EventMapper eventMapper,
            GroupAccessService groupAccessService,
            UserService userService,
            ApplicationEventPublisher eventPublisher,
            DistributionReadinessPort distributionReadinessPort,
            EventCloseReadinessPort eventCloseReadinessPort,
            EventDebtLockPort eventDebtLockPort,
            EventSelectionCleanupPort eventSelectionCleanupPort,
            EventDebtCleanupPort eventDebtCleanupPort) {
        this.eventRepository = eventRepository;
        this.eventParticipantRepository = eventParticipantRepository;
        this.eventMapper = eventMapper;
        this.groupAccessService = groupAccessService;
        this.userService = userService;
        this.eventPublisher = eventPublisher;
        this.distributionReadinessPort = distributionReadinessPort;
        this.eventCloseReadinessPort = eventCloseReadinessPort;
        this.eventDebtLockPort = eventDebtLockPort;
        this.eventSelectionCleanupPort = eventSelectionCleanupPort;
        this.eventDebtCleanupPort = eventDebtCleanupPort;
    }

    @Override
    public Event create(
            long groupId, String name, String description, long payerId, long creatorId, int expectedParticipantCount) {
        validateName(name);
        groupAccessService.requireMember(groupId, creatorId);
        requireUserExists(payerId);
        requireUserExists(creatorId);
        requirePayerIsGroupMember(groupId, payerId);

        var now = Instant.now();
        var entity = new EventEntity();
        entity.setGroupId(groupId);
        entity.setName(name.trim());
        entity.setDescription(normalizeDescription(description));
        entity.setPayerId(payerId);
        entity.setCreatedBy(creatorId);
        entity.setInviteCode(InviteCodes.random());
        entity.setStatus(EventStatus.DRAFT);
        entity.setExpectedParticipantCount(expectedParticipantCount);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        entity = eventRepository.save(entity);

        addSeedParticipants(entity.getId(), creatorId, payerId);
        int joined = (int) eventParticipantRepository.countByEventId(entity.getId());
        validateExpectedCount(expectedParticipantCount, joined);
        return eventMapper.toDomain(entity);
    }

    @Override
    public Event update(
            long eventId,
            long requesterId,
            String name,
            String description,
            long payerId,
            int expectedParticipantCount) {
        validateName(name);
        var entity = getActiveEvent(eventId);
        groupAccessService.requireMember(entity.getGroupId(), requesterId);
        requireDraft(entity);
        requirePayerIsGroupMember(entity.getGroupId(), payerId);
        requireUserExists(payerId);
        addParticipant(eventId, payerId);
        validateExpectedCount(expectedParticipantCount, eventParticipantRepository.countByEventId(eventId));

        entity.setName(name.trim());
        entity.setDescription(normalizeDescription(description));
        entity.setPayerId(payerId);
        entity.setExpectedParticipantCount(expectedParticipantCount);
        entity.setUpdatedAt(Instant.now());
        return eventMapper.toDomain(eventRepository.save(entity));
    }

    @Override
    public Event setComposite(long eventId, long requesterId, boolean composite) {
        var entity = getActiveEvent(eventId);
        groupAccessService.requireMember(entity.getGroupId(), requesterId);
        requireDraft(entity);
        if (entity.getPayerId() != requesterId && entity.getCreatedBy() != requesterId) {
            throw new DomainException(ErrorCode.AUTHORIZATION_ERROR, "Составной чек может включить организатор");
        }
        entity.setComposite(composite);
        entity.setUpdatedAt(Instant.now());
        return eventMapper.toDomain(eventRepository.save(entity));
    }

    @Override
    public Event join(long eventId, long userId) {
        var entity = getActiveEvent(eventId);
        groupAccessService.requireMember(entity.getGroupId(), userId);
        if (eventParticipantRepository.existsByEventIdAndUserId(eventId, userId)) {
            reopenDistributionIfUnclaimedUnits(entity);
            return eventMapper.toDomain(getActiveEvent(eventId));
        }
        if (entity.getStatus() == EventStatus.COMPLETED) {
            throw new EventCannotJoinException();
        }
        if (eventParticipantRepository.countByEventId(eventId) >= entity.getExpectedParticipantCount()) {
            throw new EventFullException();
        }
        addParticipant(eventId, userId, isSelectionCompletedForUpdate(eventId, entity.getPayerId()));
        eventPublisher.publishEvent(new EventParticipantsChanged(eventId, entity.getGroupId()));
        reopenDistributionIfUnclaimedUnits(entity);
        return eventMapper.toDomain(getActiveEvent(eventId));
    }

    private void reopenDistributionIfUnclaimedUnits(EventEntity entity) {
        if (entity.getStatus() != EventStatus.CALCULATED) {
            return;
        }
        if (!distributionReadinessPort.hasUnclaimedSelectableUnits(entity.getId())) {
            return;
        }
        revertCalculatedToDistribution(entity.getId());
        entity.setStatus(EventStatus.DISTRIBUTION);
    }

    @Override
    public Event leave(long eventId, long userId) {
        var entity = getActiveEvent(eventId);
        requireParticipant(eventId, userId);
        if (entity.getPayerId() == userId || entity.getCreatedBy() == userId) {
            throw new EventCannotLeaveException();
        }
        if (entity.getStatus() == EventStatus.COMPLETED) {
            throw new EventCannotLeaveException();
        }
        if (eventDebtLockPort.hasAnyDebts(eventId)) {
            throw new EventCannotLeaveException("Нельзя выйти после начала расчётов");
        }
        removeParticipantRecord(eventId, userId, entity.getGroupId());
        return eventMapper.toDomain(entity);
    }

    @Override
    public Event revertToDraft(long eventId, long requesterId) {
        var entity = getActiveEvent(eventId);
        if (entity.getPayerId() != requesterId && entity.getCreatedBy() != requesterId) {
            throw new EventRevertAccessRequiredException();
        }
        if (entity.getStatus() == EventStatus.DRAFT) {
            return eventMapper.toDomain(entity);
        }
        if (entity.getStatus() != EventStatus.DISTRIBUTION && entity.getStatus() != EventStatus.CALCULATED) {
            throw new EventCannotRevertToDraftException();
        }
        if (eventDebtLockPort.hasAnyDebts(eventId)) {
            throw new EventCannotRevertToDraftException();
        }

        eventSelectionCleanupPort.removeSelectionsForEvent(eventId);
        clearAllSelectionCompleted(eventId);
        eventDebtCleanupPort.deleteUnpaidDebts(eventId);

        entity.setStatus(EventStatus.DRAFT);
        entity.setUpdatedAt(Instant.now());
        entity = eventRepository.save(entity);
        return eventMapper.toDomain(entity);
    }

    @Override
    public Event removeParticipant(long eventId, long requesterId, long targetUserId) {
        var entity = getActiveEvent(eventId);
        if (!entity.getCreatedBy().equals(requesterId)) {
            try {
                groupAccessService.requireOwner(entity.getGroupId(), requesterId);
            } catch (GroupMemberAccessRequiredException | GroupOwnerAccessRequiredException ex) {
                throw new EventCannotRemoveParticipantException();
            }
        }
        requireParticipant(eventId, targetUserId);
        if (entity.getPayerId() == targetUserId || entity.getCreatedBy() == targetUserId) {
            throw new EventCannotRemoveParticipantException();
        }
        if (entity.getStatus() == EventStatus.COMPLETED) {
            throw new EventCannotRemoveParticipantException();
        }
        if (eventDebtCleanupPort.hasDebtAsCreditor(eventId, targetUserId)
                || eventDebtCleanupPort.hasPaidDebtAsDebtor(eventId, targetUserId)) {
            throw new EventCannotRemoveParticipantException();
        }
        eventDebtCleanupPort.deleteDebtsForParticipant(eventId, targetUserId);
        removeParticipantRecord(eventId, targetUserId, entity.getGroupId());
        reopenDistributionIfUnclaimedUnits(entity);
        return eventMapper.toDomain(getActiveEvent(eventId));
    }

    @Override
    public Event updateExpectedParticipantCount(long eventId, long requesterId, int expectedParticipantCount) {
        var entity = getActiveEvent(eventId);
        groupAccessService.requireMember(entity.getGroupId(), requesterId);
        if (entity.getPayerId() != requesterId && entity.getCreatedBy() != requesterId) {
            throw new EventCannotChangeCapacityException();
        }
        if (entity.getStatus() != EventStatus.DRAFT) {
            throw new EventCannotChangeCapacityException();
        }
        validateExpectedCount(expectedParticipantCount, eventParticipantRepository.countByEventId(eventId));
        entity.setExpectedParticipantCount(expectedParticipantCount);
        entity.setUpdatedAt(Instant.now());
        entity = eventRepository.save(entity);
        eventPublisher.publishEvent(new EventParticipantsChanged(eventId, entity.getGroupId()));
        return eventMapper.toDomain(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Event> findById(long eventId) {
        return eventRepository.findById(eventId).map(eventMapper::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<Event> listByGroup(long groupId, long requesterId, PageRequest pageRequest) {
        groupAccessService.requireMember(groupId, requesterId);
        var page = eventRepository.findByGroupIdOrderByCreatedAtDesc(
                groupId, org.springframework.data.domain.PageRequest.of(pageRequest.page(), pageRequest.size()));
        var items = page.getContent().stream().map(eventMapper::toDomain).toList();
        return PageResult.of(items, pageRequest, page.getTotalElements());
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<Event> listOneOffForUser(long userId, PageRequest pageRequest) {
        var page = eventRepository.findOneOffByMemberUserId(
                userId, org.springframework.data.domain.PageRequest.of(pageRequest.page(), pageRequest.size()));
        var items = page.getContent().stream().map(eventMapper::toDomain).toList();
        return PageResult.of(items, pageRequest, page.getTotalElements());
    }

    @Override
    public void delete(long eventId, long requesterId) {
        var entity = getActiveEvent(eventId);
        groupAccessService.requireMember(entity.getGroupId(), requesterId);
        requireDeleteAccess(entity, requesterId);
        entity.setDeletedAt(Instant.now());
        entity.setUpdatedAt(Instant.now());
        eventRepository.save(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public long getEventGroupId(long eventId) {
        return getActiveEvent(eventId).getGroupId();
    }

    @Override
    @Transactional(readOnly = true)
    public String inviteCode(long eventId) {
        return getActiveEvent(eventId).getInviteCode();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Long> findIdByInviteCode(String inviteCode) {
        if (!InviteCodes.isToken(inviteCode)) {
            return Optional.empty();
        }
        return eventRepository.findByInviteCode(inviteCode).map(EventEntity::getId);
    }

    @Override
    @Transactional(readOnly = true)
    public long getPayerId(long eventId) {
        return getActiveEvent(eventId).getPayerId();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isComposite(long eventId) {
        return getActiveEvent(eventId).isComposite();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean payersRequisitesReady(long eventId) {
        for (long payerId : settlementCreditorIds(getActiveEvent(eventId))) {
            if (!PayoutRequisites.hasAny(userService.getPaymentDetails(payerId))) {
                return false;
            }
        }
        return true;
    }

    @Override
    @Transactional(readOnly = true)
    public EventStatus getStatus(long eventId) {
        return getActiveEvent(eventId).getStatus();
    }

    @Override
    public void requireParticipant(long eventId, long userId) {
        if (!eventParticipantRepository.existsByEventIdAndUserId(eventId, userId)) {
            throw new EventNotParticipantException();
        }
    }

    @Override
    @Transactional(readOnly = true)
    public long countParticipants(long eventId) {
        return eventParticipantRepository.countByEventId(eventId);
    }

    @Override
    @Transactional(readOnly = true)
    public int getExpectedParticipantCount(long eventId) {
        return getActiveEvent(eventId).getExpectedParticipantCount();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isParticipant(long eventId, long userId) {
        return eventParticipantRepository.existsByEventIdAndUserId(eventId, userId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> getParticipantUserIds(long eventId) {
        return eventParticipantRepository.findByEventId(eventId).stream()
                .map(EventParticipantEntity::getUserId)
                .sorted()
                .toList();
    }

    @Override
    public void markCalculated(long eventId) {
        var entity = getActiveEvent(eventId);
        if (entity.getStatus() != EventStatus.DISTRIBUTION) {
            throw new EventNotInDistributionException();
        }
        entity.setStatus(EventStatus.CALCULATED);
        entity.setUpdatedAt(Instant.now());
        eventRepository.save(entity);
    }

    @Override
    public Event closeByPayer(long eventId, long payerId) {
        var entity = getActiveEvent(eventId);
        if (entity.getPayerId() != payerId && entity.getCreatedBy() != payerId) {
            throw new EventCloseAccessRequiredException();
        }
        if (entity.getStatus() == EventStatus.COMPLETED) {
            return eventMapper.toDomain(entity);
        }
        if (entity.getStatus() != EventStatus.CALCULATED) {
            throw new EventNotCalculatedException();
        }
        eventCloseReadinessPort.assertReadyToClose(eventId);
        entity.setStatus(EventStatus.COMPLETED);
        entity.setUpdatedAt(Instant.now());
        entity = eventRepository.save(entity);
        eventPublisher.publishEvent(new EventCompleted(eventId, entity.getGroupId(), entity.getName()));
        return eventMapper.toDomain(entity);
    }

    @Override
    public Event sendToDistribution(long eventId, long requesterId) {
        var entity = getActiveEvent(eventId);
        requireDraft(entity);
        if (entity.getPayerId() != requesterId && entity.getCreatedBy() != requesterId) {
            throw new EventDistributionAccessRequiredException();
        }
        distributionReadinessPort.assertReadyForDistribution(eventId);
        for (long payerId : settlementCreditorIds(entity)) {
            if (!PayoutRequisites.hasAny(userService.getPaymentDetails(payerId))) {
                throw new PaymentDetailsMissingException();
            }
        }

        entity.setStatus(EventStatus.DISTRIBUTION);
        entity.setUpdatedAt(Instant.now());
        entity = eventRepository.save(entity);

        long totalKopecks = distributionReadinessPort.sumTotalKopecks(eventId);
        eventPublisher.publishEvent(new EventSentToDistribution(
                eventId, entity.getGroupId(), entity.getPayerId(), entity.getName(), totalKopecks));
        return eventMapper.toDomain(entity);
    }

    @Override
    public void ensureGroupCanBeDeleted(long groupId) {
        // Groups can be deleted regardless of event status.
    }

    @Override
    public void prepareGroupForDeletion(long groupId) {
        var now = Instant.now();
        for (var event : eventRepository.findByGroupIdOrderByCreatedAtDesc(groupId)) {
            event.setDeletedAt(now);
            event.setUpdatedAt(now);
            eventRepository.save(event);
        }
    }

    @Override
    public void assertUserIsNotPayerOfActiveEvents(long groupId, long userId) {
        if (eventRepository.existsByGroupIdAndPayerId(groupId, userId)) {
            throw new GroupMemberIsEventPayerException();
        }
    }

    @Override
    public void assertUserHasNoUnconfirmedTransfer(long groupId, long userId) {
        var eventIds = eventRepository.findByGroupIdOrderByCreatedAtDesc(groupId).stream()
                .map(EventEntity::getId)
                .toList();
        if (eventIds.isEmpty()) {
            return;
        }
        if (eventDebtCleanupPort.userHasUnconfirmedTransfer(userId, eventIds)) {
            throw new GroupMemberHasOpenDebtsException();
        }
    }

    @Override
    public void removeUserFromGroupEvents(long groupId, long userId) {
        for (var event : eventRepository.findByGroupIdOrderByCreatedAtDesc(groupId)) {
            if (!eventParticipantRepository.existsByEventIdAndUserId(event.getId(), userId)) {
                continue;
            }
            removeParticipantRecord(event.getId(), userId, groupId);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isSelectionCompleted(long eventId, long userId) {
        return eventParticipantRepository
                .findByEventIdAndUserId(eventId, userId)
                .map(participant -> participant.getSelectionCompletedAt() != null)
                .orElse(false);
    }

    @Override
    public boolean isSelectionCompletedForUpdate(long eventId, long userId) {
        return eventParticipantRepository
                .findByEventIdAndUserIdForUpdate(eventId, userId)
                .map(participant -> participant.getSelectionCompletedAt() != null)
                .orElse(false);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isCoveredByReserve(long eventId, long userId) {
        return eventParticipantRepository
                .findByEventIdAndUserId(eventId, userId)
                .map(EventParticipantEntity::isCoveredByReserve)
                .orElse(false);
    }

    @Override
    public void markSelectionCompleted(long eventId, long userId) {
        var participant = eventParticipantRepository
                .findByEventIdAndUserIdForUpdate(eventId, userId)
                .orElseThrow(EventNotParticipantException::new);
        if (participant.getSelectionCompletedAt() == null) {
            participant.setSelectionCompletedAt(Instant.now());
            eventParticipantRepository.save(participant);
        }
    }

    @Override
    public void clearSelectionCompleted(long eventId, long userId) {
        requireParticipant(eventId, userId);
        var participant = eventParticipantRepository
                .findByEventIdAndUserId(eventId, userId)
                .orElseThrow(EventNotParticipantException::new);
        participant.setSelectionCompletedAt(null);
        eventParticipantRepository.save(participant);
    }

    @Override
    public boolean allSelectionsCompleted(long eventId) {
        long total = eventParticipantRepository.countByEventId(eventId);
        long completed = eventParticipantRepository.countByEventIdAndSelectionCompletedAtIsNotNull(eventId);
        return total > 0 && total == completed;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> getSelectionCompletedParticipantUserIds(long eventId) {
        return eventParticipantRepository.findByEventId(eventId).stream()
                .filter(participant -> participant.getSelectionCompletedAt() != null)
                .map(EventParticipantEntity::getUserId)
                .sorted()
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> getIncompleteSelectionParticipantUserIds(long eventId) {
        return eventParticipantRepository.findByEventId(eventId).stream()
                .filter(participant -> participant.getSelectionCompletedAt() == null)
                .map(EventParticipantEntity::getUserId)
                .sorted()
                .toList();
    }

    @Override
    public void revertCalculatedToDistribution(long eventId) {
        var entity = getActiveEvent(eventId);
        if (entity.getStatus() != EventStatus.CALCULATED) {
            return;
        }
        entity.setStatus(EventStatus.DISTRIBUTION);
        entity.setUpdatedAt(Instant.now());
        eventRepository.save(entity);
    }

    private void addSeedParticipants(long eventId, long creatorId, long payerId) {
        addParticipant(eventId, creatorId);
        if (payerId != creatorId) {
            addParticipant(eventId, payerId);
        }
    }

    private List<Long> settlementCreditorIds(EventEntity entity) {
        return distributionReadinessPort.settlementCreditorIds(
                entity.getId(), entity.getPayerId(), entity.isComposite());
    }

    private void addParticipant(long eventId, long userId) {
        addParticipant(eventId, userId, false);
    }

    private void addParticipant(long eventId, long userId, boolean coveredByReserve) {
        if (eventParticipantRepository.existsByEventIdAndUserId(eventId, userId)) {
            return;
        }
        var participant = new EventParticipantEntity();
        participant.setEventId(eventId);
        participant.setUserId(userId);
        participant.setCoveredByReserve(coveredByReserve);
        eventParticipantRepository.save(participant);
    }

    private void clearAllSelectionCompleted(long eventId) {
        for (var participant : eventParticipantRepository.findByEventId(eventId)) {
            if (participant.getSelectionCompletedAt() == null) {
                continue;
            }
            participant.setSelectionCompletedAt(null);
            eventParticipantRepository.save(participant);
        }
    }

    private void removeParticipantRecord(long eventId, long userId, long groupId) {
        eventSelectionCleanupPort.removeSelectionsForUser(eventId, userId);
        eventDebtCleanupPort.deleteUnpaidDebt(eventId, userId);
        eventParticipantRepository.deleteByEventIdAndUserId(eventId, userId);
        eventPublisher.publishEvent(new EventParticipantsChanged(eventId, groupId));
    }

    private static void validateExpectedCount(int expectedParticipantCount, long joinedCount) {
        if (expectedParticipantCount < 2 || expectedParticipantCount > 99) {
            throw new EventExpectedParticipantCountException();
        }
        if (expectedParticipantCount < joinedCount) {
            throw new EventExpectedParticipantCountException();
        }
    }

    private EventEntity getActiveEvent(long eventId) {
        return eventRepository.findById(eventId).orElseThrow(EventNotFoundException::new);
    }

    private void requireDraft(EventEntity entity) {
        if (entity.getStatus() != EventStatus.DRAFT) {
            throw new EventNotDraftException();
        }
    }

    void requireDistribution(EventEntity entity) {
        if (entity.getStatus() != EventStatus.DISTRIBUTION) {
            throw new EventNotInDistributionException();
        }
    }

    void requireDraftForEdit(EventEntity entity) {
        requireDraft(entity);
    }

    private void requireDeleteAccess(EventEntity entity, long requesterId) {
        if (entity.getCreatedBy() == requesterId || entity.getPayerId() == requesterId) {
            return;
        }
        try {
            groupAccessService.requireOwner(entity.getGroupId(), requesterId);
        } catch (GroupMemberAccessRequiredException | GroupOwnerAccessRequiredException ex) {
            throw new EventDeleteAccessRequiredException();
        }
    }

    private void requirePayerIsGroupMember(long groupId, long payerId) {
        if (!groupAccessService.isMember(groupId, payerId)) {
            throw new PayerNotGroupMemberException();
        }
    }

    private void requireUserExists(long userId) {
        userService.findById(userId).orElseThrow(EventUserNotFoundException::new);
    }

    private static void validateName(String name) {
        if (name == null || name.isBlank()) {
            throw new EventNameRequiredException();
        }
        if (name.trim().length() > 255) {
            throw new EventNameTooLongException();
        }
    }

    private static String normalizeDescription(String description) {
        if (description == null || description.isBlank()) {
            return null;
        }
        return description.trim();
    }
}
