package skinemsya.vse.ru.receipts.application;

import java.util.List;
import skinemsya.vse.ru.receipts.domain.Receipt;

public interface ReceiptService {

    default Receipt processReceipt(long eventId, long fileId, long userId) {
        return processReceipt(eventId, List.of(fileId), null, userId);
    }

    Receipt processReceipt(long eventId, List<Long> fileIds, Long payerId, long userId);

    Receipt assignPayer(long eventId, long receiptId, long payerId, long userId);

    Receipt splitTips(long eventId, long receiptId, long userId);

    void discardPositions(long eventId, long receiptId, long userId);

    List<Receipt> listByEvent(long eventId, long userId);
}
