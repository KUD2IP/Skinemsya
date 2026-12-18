package skinemsya.vse.ru.debts.infrastructure.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import skinemsya.vse.ru.debts.domain.DebtStatus;

public interface DebtRepository extends JpaRepository<DebtEntity, Long> {

    List<DebtEntity> findByEventId(long eventId);

    boolean existsByEventId(long eventId);

    List<DebtEntity> findByDebtorId(long debtorId);

    List<DebtEntity> findByCreditorId(long creditorId);

    long countByEventIdAndStatusNot(long eventId, DebtStatus status);

    boolean existsByEventIdAndStatusNot(long eventId, DebtStatus status);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from DebtEntity debt where debt.eventId = :eventId")
    void deleteByEventId(@Param("eventId") long eventId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from DebtEntity debt where debt.eventId = :eventId and debt.status = :status")
    void deleteByEventIdAndStatus(@Param("eventId") long eventId, @Param("status") DebtStatus status);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            """
            delete from DebtEntity debt
            where debt.eventId = :eventId and debt.debtorId = :debtorId and debt.status = :status
            """)
    void deleteByEventIdAndDebtorIdAndStatus(
            @Param("eventId") long eventId, @Param("debtorId") long debtorId, @Param("status") DebtStatus status);

    List<DebtEntity> findByEventIdAndDebtorId(long eventId, long debtorId);

    Optional<DebtEntity> findByEventIdAndDebtorIdAndCreditorId(long eventId, long debtorId, long creditorId);

    boolean existsByEventIdAndStatusIn(long eventId, List<DebtStatus> statuses);

    boolean existsByDebtorIdAndEventIdInAndStatusIn(
            long debtorId, Collection<Long> eventIds, Collection<DebtStatus> statuses);

    boolean existsByDebtorIdAndEventIdAndStatus(long debtorId, long eventId, DebtStatus status);

    Optional<DebtEntity> findByIdAndEventId(long id, long eventId);
}
