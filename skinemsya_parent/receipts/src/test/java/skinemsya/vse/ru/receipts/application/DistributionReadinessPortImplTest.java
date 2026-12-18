package skinemsya.vse.ru.receipts.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionEntity;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionRepository;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionSelectionEntity;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionSelectionRepository;
import skinemsya.vse.ru.receipts.infrastructure.persistence.ReceiptRepository;

@ExtendWith(MockitoExtension.class)
class DistributionReadinessPortImplTest {

    @Mock
    private PositionRepository positionRepository;

    @Mock
    private ReceiptRepository receiptRepository;

    @Mock
    private PositionSelectionRepository selectionRepository;

    @InjectMocks
    private DistributionReadinessPortImpl readinessPort;

    @Test
    void requiresRequisitesFromAllManualPositionPayers() {
        var bowling = manualPosition(1L);
        var food = manualPosition(2L);
        var tips = manualPosition(3L);
        var secondCafe = manualPosition(2L);
        when(positionRepository.findByEventIdOrderByCreatedAtAsc(10L))
                .thenReturn(List.of(bowling, food, tips, secondCafe));
        when(receiptRepository.findByEventIdOrderByCreatedAtDesc(10L)).thenReturn(List.of());

        var creditorIds = readinessPort.settlementCreditorIds(10L, 1L, true);

        assertThat(creditorIds).containsExactly(1L, 2L, 3L);
    }

    @Test
    void detectsUnclaimedRegularUnitsAndIgnoresSharedPositions() {
        var shared = new PositionEntity();
        shared.setId(1L);
        shared.setShared(true);
        shared.setQuantity(java.math.BigDecimal.ONE);
        var leftover = new PositionEntity();
        leftover.setId(2L);
        leftover.setQuantity(java.math.BigDecimal.valueOf(2));
        var taken = new PositionSelectionEntity();
        taken.setSelectedQuantity(java.math.BigDecimal.ONE);
        when(positionRepository.findByEventIdOrderByCreatedAtAsc(10L)).thenReturn(List.of(shared, leftover));
        when(selectionRepository.findByPositionId(2L)).thenReturn(List.of(taken));

        assertThat(readinessPort.hasUnclaimedSelectableUnits(10L)).isTrue();
    }

    private static PositionEntity manualPosition(long payerId) {
        var position = new PositionEntity();
        position.setPaidByUserId(payerId);
        return position;
    }
}
