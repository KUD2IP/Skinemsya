package skinemsya.vse.ru.receipts.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import skinemsya.vse.ru.receipts.domain.ReceiptStatus;

@Entity
@Table(name = "receipts")
public class ReceiptEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", nullable = false)
    private Long eventId;

    @Column(name = "file_id", nullable = false)
    private Long fileId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ReceiptStatus status;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "ml_raw_json", columnDefinition = "jsonb")
    private String mlRawJson;

    @Column(name = "image_sha256", length = 64)
    private String imageSha256;

    @Column(name = "total_kopecks")
    private Long totalKopecks;

    @Column(name = "items_sum_kopecks")
    private Long itemsSumKopecks;

    @Column(name = "sum_warning_dismissed", nullable = false)
    private boolean sumWarningDismissed;

    @Column(name = "paid_by_user_id")
    private Long paidByUserId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getEventId() {
        return eventId;
    }

    public void setEventId(Long eventId) {
        this.eventId = eventId;
    }

    public Long getFileId() {
        return fileId;
    }

    public void setFileId(Long fileId) {
        this.fileId = fileId;
    }

    public ReceiptStatus getStatus() {
        return status;
    }

    public void setStatus(ReceiptStatus status) {
        this.status = status;
    }

    public String getMlRawJson() {
        return mlRawJson;
    }

    public void setMlRawJson(String mlRawJson) {
        this.mlRawJson = mlRawJson;
    }

    public String getImageSha256() {
        return imageSha256;
    }

    public void setImageSha256(String imageSha256) {
        this.imageSha256 = imageSha256;
    }

    public Long getTotalKopecks() {
        return totalKopecks;
    }

    public void setTotalKopecks(Long totalKopecks) {
        this.totalKopecks = totalKopecks;
    }

    public Long getItemsSumKopecks() {
        return itemsSumKopecks;
    }

    public void setItemsSumKopecks(Long itemsSumKopecks) {
        this.itemsSumKopecks = itemsSumKopecks;
    }

    public boolean isSumWarningDismissed() {
        return sumWarningDismissed;
    }

    public void setSumWarningDismissed(boolean sumWarningDismissed) {
        this.sumWarningDismissed = sumWarningDismissed;
    }

    public Long getPaidByUserId() {
        return paidByUserId;
    }

    public void setPaidByUserId(Long paidByUserId) {
        this.paidByUserId = paidByUserId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
