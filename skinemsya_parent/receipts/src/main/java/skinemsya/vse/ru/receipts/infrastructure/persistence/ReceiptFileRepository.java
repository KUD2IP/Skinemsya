package skinemsya.vse.ru.receipts.infrastructure.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReceiptFileRepository extends JpaRepository<ReceiptFileEntity, Long> {

    List<ReceiptFileEntity> findByReceiptIdOrderBySortOrderAsc(long receiptId);

    void deleteByReceiptId(long receiptId);

    boolean existsByFileId(long fileId);
}
