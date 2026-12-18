package skinemsya.vse.ru.debts.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import skinemsya.vse.ru.debts.domain.DebtStatus;
import skinemsya.vse.ru.debts.infrastructure.persistence.DebtEntity;
import skinemsya.vse.ru.debts.infrastructure.persistence.DebtRepository;
import skinemsya.vse.ru.events.application.EventAccessPort;
import skinemsya.vse.ru.events.domain.EventStatus;

@ExtendWith(MockitoExtension.class)
class DebtServiceImplCompositeTest {

    @Mock
    private DebtRepository debtRepository;

    @Mock
    private ReceiptDataPort receiptDataPort;

    @Mock
    private EventAccessPort eventAccessPort;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private DebtServiceImpl debtService;

    @Test
    void createsDirectDebtsForBowlingFoodTipsAndSecondCafe() {
        givenCompositeEvent(4, 4);
        givenBowlingPositions();

        debtService.upsertDebtForParticipant(10L, 4L);

        assertThat(capturedDebts())
                .extracting(DebtEntity::getCreditorId, DebtEntity::getAmountKopecks)
                .containsExactlyInAnyOrder(tuple(1L, 100_000L), tuple(2L, 125_000L), tuple(3L, 7_500L));
    }

    @Test
    void neverChangesDebtAfterParticipantCompletedSelection() {
        when(eventAccessPort.getStatus(10L)).thenReturn(EventStatus.DISTRIBUTION);
        var existing = debt(4L, 2L, 125_000L);
        when(debtRepository.findByEventIdAndDebtorId(10L, 4L)).thenReturn(List.of(existing));

        debtService.upsertDebtForParticipant(10L, 4L);

        verify(debtRepository, never()).save(any());
        verify(receiptDataPort, never()).getPositions(10L);
        assertThat(existing.getAmountKopecks()).isEqualTo(125_000L);
    }

    @Test
    void chargesSplitShareFromOwnSelectionWithoutWaitingForOthers() {
        givenCompositeEvent(5, 5);
        when(eventAccessPort.isCoveredByReserve(10L, 4L)).thenReturn(false);
        when(receiptDataPort.getPositions(10L))
                .thenReturn(List.of(new ReceiptDataPort.PositionData(1L, 100_000L, false, BigDecimal.ONE, 1L, 5)));
        when(receiptDataPort.getSelections(10L)).thenReturn(List.of(selection(1L, 4L, 1)));
        when(receiptDataPort.getSharedTargets(10L)).thenReturn(List.of());
        when(debtRepository.findByEventIdAndDebtorId(10L, 4L)).thenReturn(List.of());

        debtService.upsertDebtForParticipant(10L, 4L);

        assertThat(capturedDebts())
                .extracting(DebtEntity::getDebtorId, DebtEntity::getCreditorId, DebtEntity::getAmountKopecks)
                .containsExactly(tuple(4L, 1L, 20_000L));
    }

    void reservePayerCoversUnjoinedShares() {
        givenCompositeEvent(4, 2);
        when(receiptDataPort.getPositions(10L)).thenReturn(List.of(sharedPosition(1L, 400_000L, 2L)));

        debtService.upsertDebtForParticipant(10L, 1L);

        assertThat(capturedDebts())
                .extracting(DebtEntity::getCreditorId, DebtEntity::getAmountKopecks)
                .containsExactly(tuple(2L, 300_000L));
    }

    @Test
    void lateParticipantRepaysReserveWithoutChangingEarlierDebt() {
        givenCompositeEvent(4, 4);
        when(eventAccessPort.isCoveredByReserve(10L, 3L)).thenReturn(true);
        when(receiptDataPort.getPositions(10L)).thenReturn(List.of(sharedPosition(1L, 400_000L, 2L)));

        debtService.upsertDebtForParticipant(10L, 3L);

        assertThat(capturedDebts())
                .extracting(DebtEntity::getCreditorId, DebtEntity::getAmountKopecks)
                .containsExactly(tuple(1L, 100_000L));
    }

    @Test
    void regularPositionShareDependsOnlyOnOwnQuantity() {
        givenCompositeEvent(3, 3);
        when(receiptDataPort.getPositions(10L)).thenReturn(List.of(regularPosition(1L, 100L, 3, 1L)));
        when(receiptDataPort.getSelections(10L)).thenReturn(List.of(selection(1L, 2L, 1), selection(1L, 3L, 2)));

        debtService.upsertDebtForParticipant(10L, 2L);

        assertThat(capturedDebts())
                .extracting(DebtEntity::getCreditorId, DebtEntity::getAmountKopecks)
                .containsExactly(tuple(1L, 33L));
    }

    @Test
    void finalCalculationDoesNotDeleteOrRecalculateExistingDebts() {
        when(eventAccessPort.getStatus(10L)).thenReturn(EventStatus.DISTRIBUTION);
        when(eventAccessPort.getSelectionCompletedParticipantUserIds(10L)).thenReturn(List.of(4L));
        var existing = debt(4L, 2L, 125_000L);
        when(debtRepository.findByEventIdAndDebtorId(10L, 4L)).thenReturn(List.of(existing));
        when(debtRepository.findByEventId(10L)).thenReturn(List.of(existing));

        var result = debtService.calculate(10L);

        verify(eventAccessPort).markCalculated(10L);
        verify(debtRepository, never()).deleteByEventId(10L);
        verify(debtRepository, never()).deleteByEventIdAndStatus(10L, DebtStatus.UNPAID);
        verify(debtRepository, never()).save(any());
        assertThat(result).hasSize(1);
        assertThat(result.getFirst().amountKopecks()).isEqualTo(125_000L);
    }

    private void givenCompositeEvent(int expectedCount, long joinedCount) {
        when(eventAccessPort.getStatus(10L)).thenReturn(EventStatus.DISTRIBUTION);
        when(eventAccessPort.getPayerId(10L)).thenReturn(1L);
        when(eventAccessPort.isComposite(10L)).thenReturn(true);
        when(eventAccessPort.getExpectedParticipantCount(10L)).thenReturn(expectedCount);
        when(eventAccessPort.countParticipants(10L)).thenReturn(joinedCount);
    }

    private void givenBowlingPositions() {
        when(receiptDataPort.getPositions(10L))
                .thenReturn(List.of(
                        sharedPosition(1L, 400_000L, 1L),
                        sharedPosition(2L, 300_000L, 2L),
                        sharedPosition(3L, 30_000L, 3L),
                        sharedPosition(4L, 200_000L, 2L)));
    }

    private List<DebtEntity> capturedDebts() {
        var captor = ArgumentCaptor.forClass(DebtEntity.class);
        verify(debtRepository, org.mockito.Mockito.atLeastOnce()).save(captor.capture());
        return captor.getAllValues();
    }

    private static ReceiptDataPort.PositionData sharedPosition(long id, long amount, long payerId) {
        return new ReceiptDataPort.PositionData(id, amount, true, BigDecimal.ONE, payerId);
    }

    private static ReceiptDataPort.PositionData regularPosition(long id, long amount, int quantity, long payerId) {
        return new ReceiptDataPort.PositionData(id, amount, false, BigDecimal.valueOf(quantity), payerId);
    }

    private static ReceiptDataPort.SelectionData selection(long positionId, long userId, int quantity) {
        return new ReceiptDataPort.SelectionData(positionId, userId, BigDecimal.valueOf(quantity));
    }

    private static DebtEntity debt(long debtorId, long creditorId, long amount) {
        var entity = new DebtEntity();
        entity.setId(1L);
        entity.setEventId(10L);
        entity.setDebtorId(debtorId);
        entity.setCreditorId(creditorId);
        entity.setAmountKopecks(amount);
        entity.setStatus(DebtStatus.UNPAID);
        entity.setCreatedAt(Instant.now());
        entity.setUpdatedAt(Instant.now());
        return entity;
    }
}
