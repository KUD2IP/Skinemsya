package skinemsya.vse.ru.receipts.application;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import skinemsya.vse.ru.events.application.DistributionReadinessPort;
import skinemsya.vse.ru.events.domain.exception.NoPositionsException;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionRepository;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionSelectionRepository;
import skinemsya.vse.ru.receipts.infrastructure.persistence.ReceiptRepository;

@Service
@Transactional(readOnly = true)
public class DistributionReadinessPortImpl implements DistributionReadinessPort {

    private final PositionRepository positionRepository;
    private final ReceiptRepository receiptRepository;
    private final PositionSelectionRepository selectionRepository;

    public DistributionReadinessPortImpl(
            PositionRepository positionRepository,
            ReceiptRepository receiptRepository,
            PositionSelectionRepository selectionRepository) {
        this.positionRepository = positionRepository;
        this.receiptRepository = receiptRepository;
        this.selectionRepository = selectionRepository;
    }

    @Override
    public void assertReadyForDistribution(long eventId) {
        if (countPositions(eventId) < 1) {
            throw new NoPositionsException();
        }
    }

    @Override
    public long countPositions(long eventId) {
        return positionRepository.countByEventId(eventId);
    }

    @Override
    public long sumTotalKopecks(long eventId) {
        return positionRepository.sumTotalPriceKopecksByEventId(eventId);
    }

    @Override
    public List<Long> settlementCreditorIds(long eventId, long eventPayerId, boolean composite) {
        var positions = positionRepository.findByEventIdOrderByCreatedAtAsc(eventId);
        if (positions.isEmpty() || !composite) {
            return List.of(eventPayerId);
        }
        var paidByReceipt = new HashMap<Long, Long>();
        for (var receipt : receiptRepository.findByEventIdOrderByCreatedAtDesc(eventId)) {
            paidByReceipt.put(receipt.getId(), receipt.getPaidByUserId());
        }
        var creditors = new LinkedHashSet<Long>();
        for (var position : positions) {
            if (position.getReceiptId() == null) {
                creditors.add(position.getPaidByUserId() != null ? position.getPaidByUserId() : eventPayerId);
                continue;
            }
            Long payerId = paidByReceipt.get(position.getReceiptId());
            creditors.add(payerId != null ? payerId : eventPayerId);
        }
        if (creditors.isEmpty()) {
            return List.of(eventPayerId);
        }
        return List.copyOf(creditors);
    }

    @Override
    public boolean hasUnclaimedSelectableUnits(long eventId) {
        for (var position : positionRepository.findByEventIdOrderByCreatedAtAsc(eventId)) {
            if (position.isShared()) {
                continue;
            }
            int claimed = 0;
            for (var selection : selectionRepository.findByPositionId(position.getId())) {
                claimed += PositionAvailabilityService.toIntUnits(selection.getSelectedQuantity());
            }
            if (claimed < PositionAvailabilityService.claimUnits(position)) {
                return true;
            }
        }
        return false;
    }
}
