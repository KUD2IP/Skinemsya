package skinemsya.vse.ru.receipts.application;

import java.math.BigDecimal;
import java.util.List;
import skinemsya.vse.ru.receipts.domain.Position;

public interface PositionService {

    Position addManual(
            long eventId, long userId, String name, BigDecimal quantity, long totalPriceKopecks, Long payerId);

    Position update(
            long positionId, long userId, String name, BigDecimal quantity, long totalPriceKopecks, Long payerId);

    void delete(long positionId, long userId);

    List<Position> listByEvent(long eventId, long userId);

    Position markShared(long positionId, long userId, boolean forAll, List<Long> targetUserIds);

    Position unmarkShared(long positionId, long userId);

    Position split(long positionId, long userId, int shareCount);

    Position unsplit(long positionId, long userId);

    long countByEvent(long eventId);
}
