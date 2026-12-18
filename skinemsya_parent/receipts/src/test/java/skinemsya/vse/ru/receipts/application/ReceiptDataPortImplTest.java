package skinemsya.vse.ru.receipts.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionEntity;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionRepository;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionSelectionRepository;
import skinemsya.vse.ru.receipts.infrastructure.persistence.ReceiptRepository;
import skinemsya.vse.ru.receipts.infrastructure.persistence.SharedPositionTargetRepository;

@ExtendWith(MockitoExtension.class)
class ReceiptDataPortImplTest {

    @Mock
    private PositionRepository positionRepository;

    @Mock
    private PositionSelectionRepository selectionRepository;

    @Mock
    private SharedPositionTargetRepository sharedTargetRepository;

    @Mock
    private ReceiptRepository receiptRepository;

    @InjectMocks
    private ReceiptDataPortImpl receiptDataPort;

    @Test
    void exposesManualPositionPayerForDebtCalculation() {
        var position = new PositionEntity();
        position.setId(10L);
        position.setEventId(1L);
        position.setQuantity(BigDecimal.ONE);
        position.setTotalPriceKopecks(400_000L);
        position.setShared(true);
        position.setPaidByUserId(2L);
        when(positionRepository.findByEventIdOrderByCreatedAtAsc(1L)).thenReturn(List.of(position));
        when(receiptRepository.findByEventIdOrderByCreatedAtDesc(1L)).thenReturn(List.of());

        var positions = receiptDataPort.getPositions(1L);

        assertThat(positions).singleElement().satisfies(item -> assertThat(item.paidByUserId())
                .isEqualTo(2L));
    }
}
