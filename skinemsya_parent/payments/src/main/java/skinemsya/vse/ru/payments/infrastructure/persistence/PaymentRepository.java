package skinemsya.vse.ru.payments.infrastructure.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import skinemsya.vse.ru.payments.domain.PaymentStatus;

public interface PaymentRepository extends JpaRepository<PaymentEntity, Long> {

    Optional<PaymentEntity> findByDebtId(long debtId);

    List<PaymentEntity> findByDebtIdIn(List<Long> debtIds);

    Optional<PaymentEntity> findByScreenshotFileId(long screenshotFileId);

    List<PaymentEntity> findByStatus(PaymentStatus status);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from PaymentEntity payment where payment.debtId in :debtIds")
    void deleteByDebtIdIn(@Param("debtIds") Collection<Long> debtIds);
}
