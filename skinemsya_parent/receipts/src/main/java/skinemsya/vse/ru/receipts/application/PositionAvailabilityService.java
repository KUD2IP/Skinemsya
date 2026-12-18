package skinemsya.vse.ru.receipts.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionEntity;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionSelectionEntity;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionSelectionRepository;

@Service
@Transactional(readOnly = true)
public class PositionAvailabilityService {

    private final PositionSelectionRepository selectionRepository;

    public PositionAvailabilityService(PositionSelectionRepository selectionRepository) {
        this.selectionRepository = selectionRepository;
    }

    public PositionAvailability availabilityFor(PositionEntity position, long userId) {
        if (position.isShared()) {
            int totalUnits = toIntUnits(position.getQuantity());
            return new PositionAvailability(totalUnits, totalUnits, 0);
        }

        int totalUnits = claimUnits(position);
        int mySelected = selectionRepository
                .findByPositionIdAndUserId(position.getId(), userId)
                .map(selection -> toIntUnits(selection.getSelectedQuantity()))
                .orElse(0);
        int selectedByOthers = toIntUnits(selectionRepository.sumSelectedByOthers(position.getId(), userId));
        int remaining = Math.max(0, totalUnits - selectedByOthers);
        boolean soldOut = remaining <= 0 && mySelected <= 0;
        return new PositionAvailability(totalUnits, remaining, mySelected, soldOut);
    }

    public Map<Long, List<Selector>> selectorsByPositionId(List<Long> positionIds) {
        if (positionIds == null || positionIds.isEmpty()) {
            return Map.of();
        }
        return selectionRepository.findByPositionIdIn(positionIds).stream()
                .collect(Collectors.groupingBy(
                        PositionSelectionEntity::getPositionId,
                        Collectors.mapping(
                                selection -> new Selector(
                                        selection.getUserId(), toIntUnits(selection.getSelectedQuantity())),
                                Collectors.toList())));
    }

    public void requireAvailableQuantity(PositionEntity position, long userId, BigDecimal requestedQuantity) {
        if (position.isShared()) {
            return;
        }
        var availability = availabilityFor(position, userId);
        int requested = toIntUnits(requestedQuantity);
        int maxAllowed = availability.remainingQuantity();
        if (requested > maxAllowed) {
            throw new skinemsya.vse.ru.receipts.domain.exception.SelectionExceedsAvailableQuantityException();
        }
    }

    static int claimUnits(PositionEntity position) {
        if (position.getSplitCount() != null && position.getSplitCount() > 1) {
            return position.getSplitCount();
        }
        return toIntUnits(position.getQuantity());
    }

    static int toIntUnits(BigDecimal quantity) {
        if (quantity == null) {
            return 0;
        }
        int units = quantity.setScale(0, RoundingMode.DOWN).intValue();
        if (units <= 0 && quantity.compareTo(BigDecimal.ZERO) > 0) {
            return 1;
        }
        return units;
    }

    public record Selector(long userId, int quantity) {}

    public record PositionAvailability(
            int totalQuantity, int remainingQuantity, int mySelectedQuantity, boolean soldOut) {
        public PositionAvailability(int totalQuantity, int remainingQuantity, int mySelectedQuantity) {
            this(
                    totalQuantity,
                    remainingQuantity,
                    mySelectedQuantity,
                    remainingQuantity <= 0 && mySelectedQuantity <= 0);
        }
    }
}
