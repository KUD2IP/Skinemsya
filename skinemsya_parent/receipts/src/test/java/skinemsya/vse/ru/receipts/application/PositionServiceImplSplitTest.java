package skinemsya.vse.ru.receipts.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import skinemsya.vse.ru.events.application.EventAccessPort;
import skinemsya.vse.ru.events.domain.EventStatus;
import skinemsya.vse.ru.receipts.domain.exception.PositionCannotBeSplitException;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionEntity;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionRepository;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionSelectionEntity;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionSelectionRepository;
import skinemsya.vse.ru.receipts.infrastructure.persistence.ReceiptRepository;
import skinemsya.vse.ru.receipts.infrastructure.persistence.SharedPositionTargetRepository;

@ExtendWith(MockitoExtension.class)
class PositionServiceImplSplitTest {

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
    }

    @Test
    void splitsSingleQuantityPositionIntoShares() {
        var entity = wings();
        when(positionRepository.findById(10L)).thenReturn(Optional.of(entity));
        when(eventAccessPort.getStatus(1L)).thenReturn(EventStatus.DISTRIBUTION);
        when(eventAccessPort.getExpectedParticipantCount(1L)).thenReturn(10);
        when(selectionRepository.findByPositionId(10L)).thenReturn(List.of());
        when(positionRepository.save(entity)).thenReturn(entity);

        var position = service.split(10L, 7L, 5);

        assertThat(position.splitCount()).isEqualTo(5);
        assertThat(position.quantity()).isEqualByComparingTo(BigDecimal.ONE);
    }

    @Test
    void rejectsSplitAfterSelectorConfirmed() {
        var entity = wings();
        var selection = new PositionSelectionEntity();
        selection.setPositionId(10L);
        selection.setUserId(3L);
        selection.setSelectedQuantity(BigDecimal.ONE);
        when(positionRepository.findById(10L)).thenReturn(Optional.of(entity));
        when(eventAccessPort.getStatus(1L)).thenReturn(EventStatus.DISTRIBUTION);
        when(eventAccessPort.getExpectedParticipantCount(1L)).thenReturn(10);
        when(eventAccessPort.isSelectionCompleted(1L, 7L)).thenReturn(false);
        when(selectionRepository.findByPositionId(10L)).thenReturn(List.of(selection));
        when(eventAccessPort.isSelectionCompleted(1L, 3L)).thenReturn(true);

        assertThatThrownBy(() -> service.split(10L, 7L, 5)).isInstanceOf(PositionCannotBeSplitException.class);
    }

    @Test
    void changesShareCountWhileNobodyConfirmed() {
        var entity = wings();
        entity.setSplitCount(2);
        var selection = new PositionSelectionEntity();
        selection.setPositionId(10L);
        selection.setUserId(7L);
        selection.setSelectedQuantity(BigDecimal.ONE);
        when(positionRepository.findById(10L)).thenReturn(Optional.of(entity));
        when(eventAccessPort.getStatus(1L)).thenReturn(EventStatus.DISTRIBUTION);
        when(eventAccessPort.getExpectedParticipantCount(1L)).thenReturn(10);
        when(eventAccessPort.isSelectionCompleted(1L, 7L)).thenReturn(false);
        when(selectionRepository.findByPositionId(10L)).thenReturn(List.of(selection));
        when(positionRepository.save(entity)).thenReturn(entity);

        var position = service.split(10L, 7L, 3);

        assertThat(position.splitCount()).isEqualTo(3);
    }

    @Test
    void rejectsShrinkingBelowClaimedShares() {
        var entity = wings();
        entity.setSplitCount(3);
        var first = new PositionSelectionEntity();
        first.setUserId(7L);
        first.setSelectedQuantity(BigDecimal.ONE);
        var second = new PositionSelectionEntity();
        second.setUserId(3L);
        second.setSelectedQuantity(BigDecimal.ONE);
        var third = new PositionSelectionEntity();
        third.setUserId(4L);
        third.setSelectedQuantity(BigDecimal.ONE);
        when(positionRepository.findById(10L)).thenReturn(Optional.of(entity));
        when(eventAccessPort.getStatus(1L)).thenReturn(EventStatus.DISTRIBUTION);
        when(eventAccessPort.getExpectedParticipantCount(1L)).thenReturn(10);
        when(eventAccessPort.isSelectionCompleted(1L, 7L)).thenReturn(false);
        when(selectionRepository.findByPositionId(10L)).thenReturn(List.of(first, second, third));
        when(eventAccessPort.isSelectionCompleted(1L, 3L)).thenReturn(false);
        when(eventAccessPort.isSelectionCompleted(1L, 4L)).thenReturn(false);

        assertThatThrownBy(() -> service.split(10L, 7L, 2)).isInstanceOf(PositionCannotBeSplitException.class);
    }

    @Test
    void splitsMultiUnitSharedPositionWhilePreparing() {
        var entity = wings();
        entity.setQuantity(BigDecimal.valueOf(2));
        entity.setShared(true);
        when(positionRepository.findById(10L)).thenReturn(Optional.of(entity));
        when(eventAccessPort.getStatus(1L)).thenReturn(EventStatus.DRAFT);
        when(eventAccessPort.getExpectedParticipantCount(1L)).thenReturn(14);
        when(selectionRepository.findByPositionId(10L)).thenReturn(List.of());
        when(positionRepository.save(entity)).thenReturn(entity);

        var position = service.split(10L, 7L, 10);

        assertThat(position.splitCount()).isEqualTo(10);
        assertThat(position.shared()).isFalse();
        assertThat(position.quantity()).isEqualByComparingTo(BigDecimal.valueOf(2));
        verify(sharedTargetRepository).deleteByPositionId(10L);
    }

    @Test
    void keepsSingleUnitSelectionAsOneShare() {
        var entity = wings();
        var selection = new PositionSelectionEntity();
        selection.setPositionId(10L);
        selection.setUserId(3L);
        selection.setSelectedQuantity(BigDecimal.ONE);
        when(positionRepository.findById(10L)).thenReturn(Optional.of(entity));
        when(eventAccessPort.getStatus(1L)).thenReturn(EventStatus.DISTRIBUTION);
        when(eventAccessPort.getExpectedParticipantCount(1L)).thenReturn(10);
        when(selectionRepository.findByPositionId(10L)).thenReturn(List.of(selection));
        when(positionRepository.save(entity)).thenReturn(entity);

        var position = service.split(10L, 7L, 5);

        assertThat(position.splitCount()).isEqualTo(5);
        assertThat(selection.getSelectedQuantity()).isEqualByComparingTo(BigDecimal.ONE);
        verify(selectionRepository, never()).save(selection);
    }

    @Test
    void convertsTakenUnitsToShares() {
        var entity = wings();
        entity.setQuantity(BigDecimal.valueOf(2));
        var selection = new PositionSelectionEntity();
        selection.setPositionId(10L);
        selection.setUserId(3L);
        selection.setSelectedQuantity(BigDecimal.ONE);
        when(positionRepository.findById(10L)).thenReturn(Optional.of(entity));
        when(eventAccessPort.getStatus(1L)).thenReturn(EventStatus.DISTRIBUTION);
        when(eventAccessPort.getExpectedParticipantCount(1L)).thenReturn(14);
        when(selectionRepository.findByPositionId(10L)).thenReturn(List.of(selection));
        when(positionRepository.save(entity)).thenReturn(entity);

        service.split(10L, 7L, 10);

        assertThat(selection.getSelectedQuantity()).isEqualByComparingTo(BigDecimal.valueOf(5));
        verify(selectionRepository).save(selection);
    }

    @Test
    void rejectsShareCountThatDoesNotFitTakenUnits() {
        var entity = wings();
        entity.setQuantity(BigDecimal.valueOf(2));
        var selection = new PositionSelectionEntity();
        selection.setPositionId(10L);
        selection.setUserId(3L);
        selection.setSelectedQuantity(BigDecimal.ONE);
        when(positionRepository.findById(10L)).thenReturn(Optional.of(entity));
        when(eventAccessPort.getStatus(1L)).thenReturn(EventStatus.DISTRIBUTION);
        when(eventAccessPort.getExpectedParticipantCount(1L)).thenReturn(14);
        when(selectionRepository.findByPositionId(10L)).thenReturn(List.of(selection));

        assertThatThrownBy(() -> service.split(10L, 7L, 3)).isInstanceOf(PositionCannotBeSplitException.class);
        assertThat(selection.getSelectedQuantity()).isEqualByComparingTo(BigDecimal.ONE);
    }

    @Test
    void rejectsUnsplitAfterSharesWereTaken() {
        var entity = wings();
        entity.setSplitCount(4);
        var selection = new PositionSelectionEntity();
        selection.setPositionId(10L);
        selection.setUserId(3L);
        selection.setSelectedQuantity(BigDecimal.ONE);
        when(positionRepository.findById(10L)).thenReturn(Optional.of(entity));
        when(eventAccessPort.getStatus(1L)).thenReturn(EventStatus.DISTRIBUTION);
        when(selectionRepository.findByPositionId(10L)).thenReturn(List.of(selection));

        assertThatThrownBy(() -> service.unsplit(10L, 7L)).isInstanceOf(PositionCannotBeSplitException.class);
    }

    private static PositionEntity wings() {
        var entity = new PositionEntity();
        entity.setId(10L);
        entity.setEventId(1L);
        entity.setName("Сет крыльев");
        entity.setQuantity(BigDecimal.ONE);
        entity.setTotalPriceKopecks(120_000L);
        return entity;
    }
}
