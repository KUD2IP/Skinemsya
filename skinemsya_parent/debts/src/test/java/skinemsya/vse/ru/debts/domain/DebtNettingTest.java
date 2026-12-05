package skinemsya.vse.ru.debts.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DebtNettingTest {

    @Test
    void mutualTwoHundredBetweenPayersCancels() {
        Map<Long, Map<Long, Long>> gross = new HashMap<>();
        // 1000 на пятерых: каждый, кроме плательщика, должен ему 200.
        owe(gross, 2, 1, 200);
        owe(gross, 3, 1, 200);
        owe(gross, 4, 1, 200);
        owe(gross, 5, 1, 200);
        // Из 2000 второго плательщика первый должен 200. Из 500 третьего первый не должен ничего.
        owe(gross, 1, 2, 200);

        var transfers = DebtNetting.net(gross);

        assertThat(transfers).noneMatch(transfer -> transfer.debtorId() == 1);
        assertThat(transfers).noneMatch(transfer -> transfer.debtorId() == 2 && transfer.creditorId() == 1);
        assertThat(transfers)
                .filteredOn(transfer -> transfer.debtorId() == 3 && transfer.creditorId() == 1)
                .singleElement()
                .extracting(DebtNetting.Transfer::amountKopecks)
                .isEqualTo(200L);
    }

    @Test
    void chainThroughAThirdPersonStaysTwoTransfers() {
        Map<Long, Map<Long, Long>> gross = new HashMap<>();
        owe(gross, 3, 2, 100);
        owe(gross, 2, 1, 100);

        var transfers = DebtNetting.net(gross);

        assertThat(transfers).containsExactly(new DebtNetting.Transfer(2, 1, 100), new DebtNetting.Transfer(3, 2, 100));
    }

    private static void owe(Map<Long, Map<Long, Long>> gross, long debtorId, long creditorId, long amount) {
        gross.computeIfAbsent(debtorId, ignored -> new HashMap<>()).merge(creditorId, amount, Long::sum);
    }
}
