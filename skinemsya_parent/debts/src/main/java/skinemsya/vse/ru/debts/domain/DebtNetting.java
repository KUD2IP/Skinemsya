package skinemsya.vse.ru.debts.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** Взаимозачёт пары: встречные суммы гасятся, остаётся только разница. */
public final class DebtNetting {

    private DebtNetting() {}

    public record Transfer(long debtorId, long creditorId, long amountKopecks) {}

    public static List<Transfer> net(Map<Long, Map<Long, Long>> gross) {
        if (gross == null || gross.isEmpty()) {
            return List.of();
        }
        var users = new TreeSet<Long>();
        for (var entry : gross.entrySet()) {
            users.add(entry.getKey());
            if (entry.getValue() != null) {
                users.addAll(entry.getValue().keySet());
            }
        }
        List<Long> ordered = List.copyOf(users);
        List<Transfer> result = new ArrayList<>();
        for (int leftIndex = 0; leftIndex < ordered.size(); leftIndex++) {
            for (int rightIndex = leftIndex + 1; rightIndex < ordered.size(); rightIndex++) {
                long left = ordered.get(leftIndex);
                long right = ordered.get(rightIndex);
                long net = amount(gross, left, right) - amount(gross, right, left);
                if (net > 0) {
                    result.add(new Transfer(left, right, net));
                } else if (net < 0) {
                    result.add(new Transfer(right, left, -net));
                }
            }
        }
        result.sort(Comparator.comparingLong(Transfer::debtorId).thenComparingLong(Transfer::creditorId));
        return result;
    }

    private static long amount(Map<Long, Map<Long, Long>> gross, long debtorId, long creditorId) {
        var byCreditor = gross.get(debtorId);
        if (byCreditor == null) {
            return 0L;
        }
        return byCreditor.getOrDefault(creditorId, 0L);
    }
}
