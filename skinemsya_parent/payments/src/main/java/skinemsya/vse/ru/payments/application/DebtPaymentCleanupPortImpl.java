package skinemsya.vse.ru.payments.application;

import java.util.Collection;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import skinemsya.vse.ru.debts.application.DebtPaymentCleanupPort;
import skinemsya.vse.ru.payments.infrastructure.persistence.PaymentRepository;

@Component
public class DebtPaymentCleanupPortImpl implements DebtPaymentCleanupPort {

    private final PaymentRepository paymentRepository;

    public DebtPaymentCleanupPortImpl(PaymentRepository paymentRepository) {
        this.paymentRepository = paymentRepository;
    }

    @Override
    @Transactional
    public void deleteByDebtIds(Collection<Long> debtIds) {
        if (debtIds == null || debtIds.isEmpty()) {
            return;
        }
        paymentRepository.deleteByDebtIdIn(debtIds);
    }
}
