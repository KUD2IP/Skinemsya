package skinemsya.vse.ru.receipts.application;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import skinemsya.vse.ru.debts.application.ReceiptDataPort;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionRepository;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionSelectionRepository;
import skinemsya.vse.ru.receipts.infrastructure.persistence.ReceiptRepository;
import skinemsya.vse.ru.receipts.infrastructure.persistence.SharedPositionTargetRepository;

@Service
@Transactional(readOnly = true)
public class ReceiptDataPortImpl implements ReceiptDataPort {

    private final PositionRepository positionRepository;
    private final PositionSelectionRepository selectionRepository;
    private final SharedPositionTargetRepository sharedTargetRepository;
    private final ReceiptRepository receiptRepository;

    public ReceiptDataPortImpl(
            PositionRepository positionRepository,
            PositionSelectionRepository selectionRepository,
            SharedPositionTargetRepository sharedTargetRepository,
            ReceiptRepository receiptRepository) {
        this.positionRepository = positionRepository;
        this.selectionRepository = selectionRepository;
        this.sharedTargetRepository = sharedTargetRepository;
        this.receiptRepository = receiptRepository;
    }

    @Override
    public List<PositionData> getPositions(long eventId) {
        Map<Long, Long> paidByReceipt = new HashMap<>();
        for (var receipt : receiptRepository.findByEventIdOrderByCreatedAtDesc(eventId)) {
            paidByReceipt.put(receipt.getId(), receipt.getPaidByUserId());
        }
        return positionRepository.findByEventIdOrderByCreatedAtAsc(eventId).stream()
                .map(position -> new PositionData(
                        position.getId(),
                        position.getTotalPriceKopecks(),
                        position.isShared(),
                        position.getQuantity(),
                        position.getReceiptId() == null
                                ? position.getPaidByUserId()
                                : paidByReceipt.get(position.getReceiptId()),
                        position.getSplitCount()))
                .toList();
    }

    @Override
    public List<SelectionData> getSelections(long eventId) {
        var positionIds = positionRepository.findByEventIdOrderByCreatedAtAsc(eventId).stream()
                .map(p -> p.getId())
                .toList();
        if (positionIds.isEmpty()) {
            return List.of();
        }
        return selectionRepository.findByPositionIdIn(positionIds).stream()
                .map(s -> new SelectionData(s.getPositionId(), s.getUserId(), s.getSelectedQuantity()))
                .toList();
    }

    @Override
    public List<SharedTargetData> getSharedTargets(long eventId) {
        var positionIds = positionRepository.findByEventIdOrderByCreatedAtAsc(eventId).stream()
                .map(p -> p.getId())
                .toList();
        if (positionIds.isEmpty()) {
            return List.of();
        }
        return sharedTargetRepository.findByPositionIdIn(positionIds).stream()
                .map(t -> new SharedTargetData(t.getPositionId(), t.getUserId()))
                .toList();
    }
}
