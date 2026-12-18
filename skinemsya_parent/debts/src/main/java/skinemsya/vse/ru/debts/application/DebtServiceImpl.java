package skinemsya.vse.ru.debts.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import skinemsya.vse.ru.common.event.DebtsCalculated;
import skinemsya.vse.ru.debts.domain.Debt;
import skinemsya.vse.ru.debts.domain.DebtStatus;
import skinemsya.vse.ru.debts.domain.DebtSummary;
import skinemsya.vse.ru.debts.domain.exception.DebtNotFoundException;
import skinemsya.vse.ru.debts.infrastructure.persistence.DebtEntity;
import skinemsya.vse.ru.debts.infrastructure.persistence.DebtRepository;
import skinemsya.vse.ru.events.application.EventAccessPort;
import skinemsya.vse.ru.events.domain.EventStatus;
import skinemsya.vse.ru.events.domain.exception.EventNotInDistributionException;

@Service
@Transactional
public class DebtServiceImpl implements DebtService {

    private final DebtRepository debtRepository;
    private final ReceiptDataPort receiptDataPort;
    private final EventAccessPort eventAccessPort;
    private final ApplicationEventPublisher eventPublisher;
    private final DebtPaymentCleanupPort debtPaymentCleanupPort;

    public DebtServiceImpl(
            DebtRepository debtRepository,
            ReceiptDataPort receiptDataPort,
            EventAccessPort eventAccessPort,
            ApplicationEventPublisher eventPublisher,
            DebtPaymentCleanupPort debtPaymentCleanupPort) {
        this.debtRepository = debtRepository;
        this.receiptDataPort = receiptDataPort;
        this.eventAccessPort = eventAccessPort;
        this.eventPublisher = eventPublisher;
        this.debtPaymentCleanupPort = debtPaymentCleanupPort;
    }

    @Override
    public List<Debt> calculate(long eventId) {
        requireDistribution(eventId);
        for (long userId : eventAccessPort.getSelectionCompletedParticipantUserIds(eventId)) {
            upsertDebtForParticipant(eventId, userId);
        }
        eventAccessPort.markCalculated(eventId);
        eventPublisher.publishEvent(new DebtsCalculated(eventId));
        return findByEvent(eventId);
    }

    @Override
    public void upsertDebtForParticipant(long eventId, long userId) {
        requireDistribution(eventId);
        if (!debtRepository.findByEventIdAndDebtorId(eventId, userId).isEmpty()) {
            return;
        }

        var now = Instant.now();
        for (var entry : directTransfersForParticipant(eventId, userId).entrySet()) {
            var entity = new DebtEntity();
            entity.setEventId(eventId);
            entity.setDebtorId(userId);
            entity.setCreditorId(entry.getKey());
            entity.setAmountKopecks(entry.getValue());
            entity.setStatus(DebtStatus.UNPAID);
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            debtRepository.save(entity);
        }
    }

    @Override
    public void recalculateUnpaidDebts(long eventId) {
        var status = eventAccessPort.getStatus(eventId);
        if (status != EventStatus.DISTRIBUTION && status != EventStatus.CALCULATED) {
            return;
        }

        if (status == EventStatus.CALCULATED) {
            eventAccessPort.revertCalculatedToDistribution(eventId);
        }

        debtRepository.deleteByEventIdAndStatus(eventId, DebtStatus.UNPAID);
        for (long userId : eventAccessPort.getSelectionCompletedParticipantUserIds(eventId)) {
            upsertDebtForParticipant(eventId, userId);
        }
    }

    @Override
    public void deleteDebtsForParticipant(long eventId, long userId) {
        var debts = debtRepository.findByEventIdAndDebtorId(eventId, userId);
        if (debts.isEmpty()) {
            return;
        }
        debtPaymentCleanupPort.deleteByDebtIds(
                debts.stream().map(debt -> debt.getId()).toList());
        debtRepository.deleteAll(debts);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Debt> findByEvent(long eventId) {
        return debtRepository.findByEventId(eventId).stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public DebtSummary getSummary(long userId) {
        long owed = debtRepository.findByDebtorId(userId).stream()
                .filter(d -> d.getStatus() != DebtStatus.PAID)
                .mapToLong(DebtEntity::getAmountKopecks)
                .sum();
        long toReceive = debtRepository.findByCreditorId(userId).stream()
                .filter(d -> d.getStatus() != DebtStatus.PAID)
                .mapToLong(DebtEntity::getAmountKopecks)
                .sum();
        long unpaid = debtRepository.findByDebtorId(userId).stream()
                .filter(d -> d.getStatus() == DebtStatus.UNPAID)
                .count();
        long pending = debtRepository.findByDebtorId(userId).stream()
                .filter(d -> d.getStatus() == DebtStatus.PENDING_CONFIRMATION)
                .count();
        return new DebtSummary(owed, toReceive, unpaid, pending);
    }

    @Override
    public Debt markPendingConfirmation(long debtId) {
        var entity = debtRepository.findById(debtId).orElseThrow(DebtNotFoundException::new);
        entity.setStatus(DebtStatus.PENDING_CONFIRMATION);
        entity.setUpdatedAt(Instant.now());
        return toDomain(debtRepository.save(entity));
    }

    @Override
    public Debt close(long debtId) {
        var entity = debtRepository.findById(debtId).orElseThrow(DebtNotFoundException::new);
        entity.setStatus(DebtStatus.PAID);
        entity.setUpdatedAt(Instant.now());
        return toDomain(debtRepository.save(entity));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean allPaidForEvent(long eventId) {
        return !debtRepository.existsByEventIdAndStatusNot(eventId, DebtStatus.PAID);
    }

    private Map<Long, Long> directTransfersForParticipant(long eventId, long userId) {
        long reservePayerId = eventAccessPort.getPayerId(eventId);
        int expectedCount = eventAccessPort.getExpectedParticipantCount(eventId);

        var selections = receiptDataPort.getSelections(eventId).stream()
                .filter(selection -> selection.userId() == userId)
                .toList();
        var sharedTargets = receiptDataPort.getSharedTargets(eventId);
        Map<Long, Long> transfers = new HashMap<>();

        for (var position : receiptDataPort.getPositions(eventId)) {
            long creditorId = position.paidByUserId() != null ? position.paidByUserId() : reservePayerId;
            long share;
            if (position.shared()) {
                var targets = sharedTargets.stream()
                        .filter(target -> target.positionId() == position.id())
                        .toList();
                if (!targets.isEmpty()) {
                    if (targets.stream().noneMatch(target -> target.userId() == userId)) {
                        continue;
                    }
                    share = divideRoundedDown(position.totalPriceKopecks(), targets.size());
                } else {
                    share = divideRoundedDown(position.totalPriceKopecks(), expectedCount);
                }
            } else {
                share = selectedAmount(position, selections);
            }
            if (share <= 0 || creditorId == userId) {
                continue;
            }
            transfers.merge(creditorId, share, Math::addExact);
        }
        return transfers;
    }

    private static long selectedAmount(
            ReceiptDataPort.PositionData position, List<ReceiptDataPort.SelectionData> selections) {
        int totalUnits = position.splitCount() != null && position.splitCount() > 1
                ? position.splitCount()
                : toIntUnits(position.quantity());
        if (totalUnits <= 0) {
            return 0;
        }
        int selectedUnits = selections.stream()
                .filter(selection -> selection.positionId() == position.id())
                .mapToInt(selection -> toIntUnits(selection.selectedQuantity()))
                .sum();
        if (selectedUnits <= 0) {
            return 0;
        }
        if (selectedUnits >= totalUnits) {
            return position.totalPriceKopecks();
        }
        return BigDecimal.valueOf(position.totalPriceKopecks())
                .multiply(BigDecimal.valueOf(selectedUnits))
                .divide(BigDecimal.valueOf(totalUnits), 0, RoundingMode.DOWN)
                .longValue();
    }

    private static long divideRoundedDown(long amountKopecks, int divisor) {
        if (divisor <= 0) {
            return 0;
        }
        return amountKopecks / divisor;
    }

    private static int toIntUnits(BigDecimal quantity) {
        if (quantity == null) {
            return 0;
        }
        int units = quantity.setScale(0, RoundingMode.DOWN).intValue();
        if (units <= 0 && quantity.compareTo(BigDecimal.ZERO) > 0) {
            return 1;
        }
        return units;
    }

    private void requireDistribution(long eventId) {
        if (eventAccessPort.getStatus(eventId) != EventStatus.DISTRIBUTION) {
            throw new EventNotInDistributionException();
        }
    }

    private Debt toDomain(DebtEntity entity) {
        return new Debt(
                entity.getId(),
                entity.getEventId(),
                entity.getDebtorId(),
                entity.getCreditorId(),
                entity.getAmountKopecks(),
                entity.getStatus(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}
