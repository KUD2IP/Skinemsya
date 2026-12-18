package skinemsya.vse.ru.receipts.api.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import skinemsya.vse.ru.receipts.application.PositionAvailabilityService;
import skinemsya.vse.ru.receipts.domain.Position;
import skinemsya.vse.ru.receipts.domain.PositionSource;

public record PositionResponse(
        long id,
        long eventId,
        Long receiptId,
        String name,
        BigDecimal quantity,
        long totalPriceKopecks,
        boolean shared,
        Integer splitCount,
        boolean tips,
        boolean lowConfidence,
        boolean linesMerged,
        PositionSource source,
        Long paidByUserId,
        Instant createdAt,
        Integer remainingQuantity,
        Integer mySelectedQuantity,
        Boolean soldOut,
        List<PositionSelectorResponse> selectedBy) {
    public static PositionResponse from(Position position) {
        return from(position, null, null, null, List.of());
    }

    public static PositionResponse from(
            Position position, PositionAvailabilityService.PositionAvailability availability) {
        return from(position, availability, List.of());
    }

    public static PositionResponse from(
            Position position,
            PositionAvailabilityService.PositionAvailability availability,
            List<PositionSelectorResponse> selectedBy) {
        return from(
                position,
                availability.remainingQuantity(),
                availability.mySelectedQuantity(),
                availability.soldOut(),
                selectedBy);
    }

    public static PositionResponse from(
            Position position,
            Integer remainingQuantity,
            Integer mySelectedQuantity,
            Boolean soldOut,
            List<PositionSelectorResponse> selectedBy) {
        return new PositionResponse(
                position.id(),
                position.eventId(),
                position.receiptId(),
                position.name(),
                position.quantity(),
                position.totalPriceKopecks(),
                position.shared(),
                position.splitCount(),
                position.tips(),
                position.lowConfidence(),
                position.linesMerged(),
                position.source(),
                position.paidByUserId(),
                position.createdAt(),
                remainingQuantity,
                mySelectedQuantity,
                soldOut,
                selectedBy == null ? List.of() : selectedBy);
    }
}
