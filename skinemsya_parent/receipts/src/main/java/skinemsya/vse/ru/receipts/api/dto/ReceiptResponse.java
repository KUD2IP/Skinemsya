package skinemsya.vse.ru.receipts.api.dto;

import java.time.Instant;
import java.util.List;
import skinemsya.vse.ru.receipts.domain.Receipt;
import skinemsya.vse.ru.receipts.domain.ReceiptStatus;

public record ReceiptResponse(
        long id,
        long eventId,
        long fileId,
        ReceiptStatus status,
        Instant createdAt,
        Long totalKopecks,
        Long itemsSumKopecks,
        boolean sumMismatch,
        List<Long> fileIds,
        Long paidByUserId) {
    public static ReceiptResponse from(Receipt receipt) {
        return new ReceiptResponse(
                receipt.id(),
                receipt.eventId(),
                receipt.fileId(),
                receipt.status(),
                receipt.createdAt(),
                receipt.totalKopecks(),
                receipt.itemsSumKopecks(),
                receipt.sumMismatch(),
                receipt.fileIds(),
                receipt.paidByUserId());
    }
}
