package skinemsya.vse.ru.receipts.api.dto;

import jakarta.validation.constraints.Positive;
import java.util.List;

public record ProcessReceiptRequest(Long fileId, List<@Positive Long> fileIds, @Positive Long payerId) {

    public List<Long> resolvedFileIds() {
        if (fileIds != null && !fileIds.isEmpty()) {
            return List.copyOf(fileIds);
        }
        if (fileId != null) {
            return List.of(fileId);
        }
        return List.of();
    }
}
