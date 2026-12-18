package skinemsya.vse.ru.receipts.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import skinemsya.vse.ru.events.application.EventAccessPort;
import skinemsya.vse.ru.events.domain.EventStatus;
import skinemsya.vse.ru.receipts.domain.PositionSource;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionEntity;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionRepository;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionSelectionRepository;
import skinemsya.vse.ru.receipts.infrastructure.persistence.ReceiptRepository;
import skinemsya.vse.ru.receipts.infrastructure.persistence.SharedPositionTargetRepository;

@ExtendWith(MockitoExtension.class)
class PositionServiceImplTest {

    @Mock
    private PositionRepository positionRepository;

    @Mock
    private PositionSelectionRepository selectionRepository;

    @Mock
    private SharedPositionTargetRepository sharedTargetRepository;

    @Mock
    private ReceiptRepository receiptRepository;

    @Mock
    private EventAccessPort eventAccessPort;

    private PositionServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PositionServiceImpl(
                positionRepository, selectionRepository, sharedTargetRepository, receiptRepository, eventAccessPort);
        when(eventAccessPort.getStatus(1L)).thenReturn(EventStatus.DRAFT);
        when(eventAccessPort.isComposite(1L)).thenReturn(true);
        when(positionRepository.save(any())).thenAnswer(invocation -> {
            PositionEntity entity = invocation.getArgument(0);
            if (entity.getId() == null) {
                entity.setId(10L);
            }
            return entity;
        });
    }

    @Test
    void assignsSelectedPayerToManualPosition() {
        var position = service.addManual(1L, 7L, "Боулинг", BigDecimal.ONE, 400_000L, 2L);

        assertThat(position.paidByUserId()).isEqualTo(2L);
        verify(eventAccessPort).requireParticipant(1L, 7L);
        verify(eventAccessPort).requireParticipant(1L, 2L);
    }

    @Test
    void defaultsManualPositionPayerToCreator() {
        var position = service.addManual(1L, 7L, "Еда", BigDecimal.ONE, 300_000L, null);

        assertThat(position.paidByUserId()).isEqualTo(7L);
    }

    @Test
    void changesManualPositionPayerOnUpdate() {
        var entity = new PositionEntity();
        entity.setId(10L);
        entity.setEventId(1L);
        entity.setName("Чаевые");
        entity.setQuantity(BigDecimal.ONE);
        entity.setTotalPriceKopecks(30_000L);
        entity.setSource(PositionSource.MANUAL);
        entity.setPaidByUserId(2L);
        when(positionRepository.findById(10L)).thenReturn(Optional.of(entity));

        var position = service.update(10L, 7L, "Чаевые", BigDecimal.ONE, 30_000L, 3L);

        assertThat(position.paidByUserId()).isEqualTo(3L);
        verify(eventAccessPort).requireParticipant(1L, 3L);
    }
}
