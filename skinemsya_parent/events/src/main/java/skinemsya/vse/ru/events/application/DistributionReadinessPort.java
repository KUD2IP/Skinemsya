package skinemsya.vse.ru.events.application;

import java.util.List;

public interface DistributionReadinessPort {

    void assertReadyForDistribution(long eventId);

    long countPositions(long eventId);

    long sumTotalKopecks(long eventId);

    List<Long> settlementCreditorIds(long eventId, long eventPayerId, boolean composite);

    boolean hasUnclaimedSelectableUnits(long eventId);
}
