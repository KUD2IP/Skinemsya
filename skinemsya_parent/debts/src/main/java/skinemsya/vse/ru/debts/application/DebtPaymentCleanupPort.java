package skinemsya.vse.ru.debts.application;

import java.util.Collection;

public interface DebtPaymentCleanupPort {

    void deleteByDebtIds(Collection<Long> debtIds);
}
