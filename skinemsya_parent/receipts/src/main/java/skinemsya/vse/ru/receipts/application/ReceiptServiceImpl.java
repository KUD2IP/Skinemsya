package skinemsya.vse.ru.receipts.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import skinemsya.vse.ru.common.domain.DomainException;
import skinemsya.vse.ru.common.domain.ErrorCode;
import skinemsya.vse.ru.events.application.EventAccessPort;
import skinemsya.vse.ru.events.domain.EventStatus;
import skinemsya.vse.ru.files.application.FileService;
import skinemsya.vse.ru.integrations.application.MlServiceClient;
import skinemsya.vse.ru.integrations.domain.MlReceiptItem;
import skinemsya.vse.ru.integrations.domain.MlReceiptResponse;
import skinemsya.vse.ru.integrations.domain.ReceiptLineReconciler;
import skinemsya.vse.ru.integrations.domain.ReceiptLineStitcher;
import skinemsya.vse.ru.receipts.domain.PositionSource;
import skinemsya.vse.ru.receipts.domain.Receipt;
import skinemsya.vse.ru.receipts.domain.ReceiptStatus;
import skinemsya.vse.ru.receipts.domain.exception.ReceiptNotFoundException;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionEntity;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionRepository;
import skinemsya.vse.ru.receipts.infrastructure.persistence.PositionSelectionRepository;
import skinemsya.vse.ru.receipts.infrastructure.persistence.ReceiptEntity;
import skinemsya.vse.ru.receipts.infrastructure.persistence.ReceiptFileEntity;
import skinemsya.vse.ru.receipts.infrastructure.persistence.ReceiptFileRepository;
import skinemsya.vse.ru.receipts.infrastructure.persistence.ReceiptRepository;
import skinemsya.vse.ru.receipts.infrastructure.persistence.SharedPositionTargetRepository;

@Service
@Transactional
public class ReceiptServiceImpl implements ReceiptService {

    private static final double ITEM_LOW_CONFIDENCE = 0.7;

    private final ReceiptRepository receiptRepository;
    private final ReceiptFileRepository receiptFileRepository;
    private final PositionRepository positionRepository;
    private final PositionSelectionRepository selectionRepository;
    private final SharedPositionTargetRepository sharedTargetRepository;
    private final FileService fileService;
    private final MlServiceClient mlServiceClient;
    private final EventAccessPort eventAccessPort;
    private final ReceiptParseAccess receiptParseAccess;
    private final ObjectMapper objectMapper;

    public ReceiptServiceImpl(
            ReceiptRepository receiptRepository,
            ReceiptFileRepository receiptFileRepository,
            PositionRepository positionRepository,
            PositionSelectionRepository selectionRepository,
            SharedPositionTargetRepository sharedTargetRepository,
            FileService fileService,
            MlServiceClient mlServiceClient,
            EventAccessPort eventAccessPort,
            ReceiptParseAccess receiptParseAccess,
            ObjectMapper objectMapper) {
        this.receiptRepository = receiptRepository;
        this.receiptFileRepository = receiptFileRepository;
        this.positionRepository = positionRepository;
        this.selectionRepository = selectionRepository;
        this.sharedTargetRepository = sharedTargetRepository;
        this.fileService = fileService;
        this.mlServiceClient = mlServiceClient;
        this.eventAccessPort = eventAccessPort;
        this.receiptParseAccess = receiptParseAccess;
        this.objectMapper = objectMapper;
    }

    @Override
    public Receipt processReceipt(long eventId, List<Long> fileIds, Long payerId, long userId) {
        List<Long> photos = validatePhotos(fileIds);
        requireDraft(eventId);
        eventAccessPort.requireParticipant(eventId, userId);
        receiptParseAccess.authorizeParse(userId);

        Long paidBy = null;
        if (eventAccessPort.isComposite(eventId)) {
            long resolvedPayer = payerId != null ? payerId : userId;
            eventAccessPort.requireParticipant(eventId, resolvedPayer);
            paidBy = resolvedPayer;
        }

        var receipt = new ReceiptEntity();
        receipt.setEventId(eventId);
        receipt.setFileId(photos.get(0));
        receipt.setPaidByUserId(paidBy);
        receipt.setStatus(ReceiptStatus.PROCESSING);
        receipt.setCreatedAt(Instant.now());
        receipt = receiptRepository.save(receipt);
        savePhotoOrder(receipt.getId(), photos);

        MlReceiptResponse mlResponse;
        try {
            mlResponse = recognizePhotos(receipt, photos, userId);
            receipt.setMlRawJson(objectMapper.writeValueAsString(mlResponse));
        } catch (DomainException ex) {
            receipt.setStatus(ReceiptStatus.FAILED);
            receiptRepository.save(receipt);
            throw ex;
        } catch (Exception ex) {
            receipt.setStatus(ReceiptStatus.FAILED);
            receiptRepository.save(receipt);
            return toDomain(receipt);
        }

        if (mlResponse.items() == null || mlResponse.items().isEmpty()) {
            receipt.setStatus(ReceiptStatus.FAILED);
            receiptRepository.save(receipt);
            return toDomain(receipt);
        }

        long itemsSum = 0;
        int saved = 0;
        for (MlReceiptItem item : mlResponse.items()) {
            if (item.name() == null || item.name().isBlank() || item.quantity() <= 0 || item.totalPrice() < 0) {
                continue;
            }
            long lineKopecks = toKopecks(item.totalPrice());
            var position = new PositionEntity();
            position.setEventId(eventId);
            position.setReceiptId(receipt.getId());
            position.setName(item.name().trim());
            position.setQuantity(BigDecimal.valueOf(item.quantity()).setScale(2, RoundingMode.HALF_UP));
            position.setTotalPriceKopecks(lineKopecks);
            position.setSource(PositionSource.RECEIPT);
            position.setTips(isTips(item.name()));
            position.setLowConfidence(item.confidence() == null || item.confidence() < ITEM_LOW_CONFIDENCE);
            position.setLinesMerged(item.linesMerged());
            position.setCreatedAt(Instant.now());
            positionRepository.save(position);
            itemsSum += lineKopecks;
            saved++;
        }

        if (saved == 0) {
            receipt.setStatus(ReceiptStatus.FAILED);
            receiptRepository.save(receipt);
            return toDomain(receipt);
        }

        receipt.setItemsSumKopecks(itemsSum);
        receipt.setTotalKopecks(mlResponse.total() == null ? null : toKopecks(mlResponse.total()));
        receipt.setStatus(ReceiptStatus.PROCESSED);
        receiptRepository.save(receipt);
        receiptParseAccess.recordSuccessfulParse(userId);
        return toDomain(receipt);
    }

    @Override
    public Receipt assignPayer(long eventId, long receiptId, long payerId, long userId) {
        requireDraft(eventId);
        eventAccessPort.requireParticipant(eventId, userId);
        if (!eventAccessPort.isComposite(eventId)) {
            throw new DomainException(
                    ErrorCode.DOMAIN_RULE_VIOLATION, "Плательщика чека можно указать только в составном чеке");
        }
        eventAccessPort.requireParticipant(eventId, payerId);
        var receipt =
                receiptRepository.findByIdAndEventId(receiptId, eventId).orElseThrow(ReceiptNotFoundException::new);
        receipt.setPaidByUserId(payerId);
        return toDomain(receiptRepository.save(receipt));
    }

    @Override
    public Receipt splitTips(long eventId, long receiptId, long userId) {
        requireDraft(eventId);
        eventAccessPort.requireParticipant(eventId, userId);
        var receipt =
                receiptRepository.findByIdAndEventId(receiptId, eventId).orElseThrow(ReceiptNotFoundException::new);

        var tipsPositions = positionRepository.findByEventIdOrderByCreatedAtAsc(eventId).stream()
                .filter(PositionEntity::isTips)
                .toList();
        for (var position : tipsPositions) {
            position.setShared(true);
            positionRepository.save(position);
        }
        return toDomain(receipt);
    }

    @Override
    public void discardPositions(long eventId, long receiptId, long userId) {
        requireDraft(eventId);
        eventAccessPort.requireParticipant(eventId, userId);
        var receipt =
                receiptRepository.findByIdAndEventId(receiptId, eventId).orElseThrow(ReceiptNotFoundException::new);
        List<Long> fileIds = fileIdsOf(receipt);

        List<Long> positionIds = positionRepository.findByReceiptId(receiptId).stream()
                .filter(position -> eventId == position.getEventId())
                .map(PositionEntity::getId)
                .toList();
        if (!positionIds.isEmpty()) {
            selectionRepository.deleteByPositionIdIn(positionIds);
            sharedTargetRepository.deleteByPositionIdIn(positionIds);
            positionRepository.deleteAllById(positionIds);
            positionRepository.flush();
        }
        receiptFileRepository.deleteByReceiptId(receiptId);
        receiptFileRepository.flush();
        receiptRepository.delete(receipt);
        receiptRepository.flush();
        for (long fileId : fileIds) {
            if (receiptRepository.findByFileId(fileId).isEmpty() && !receiptFileRepository.existsByFileId(fileId)) {
                fileService.delete(fileId);
            }
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<Receipt> listByEvent(long eventId, long userId) {
        eventAccessPort.requireParticipant(eventId, userId);
        return receiptRepository.findByEventIdOrderByCreatedAtDesc(eventId).stream()
                .map(this::toDomain)
                .toList();
    }

    private MlReceiptResponse recognizePhotos(ReceiptEntity receipt, List<Long> fileIds, long userId) {
        List<MlReceiptResponse> parts = new ArrayList<>();
        for (long fileId : fileIds) {
            var file = fileService.requireById(fileId);
            byte[] imageBytes = readBytes(fileId, userId);
            if (receipt.getImageSha256() == null) {
                receipt.setImageSha256(sha256(imageBytes));
            }
            parts.add(ReceiptLineReconciler.reconcile(
                    resolveRecognition(sha256(imageBytes), imageBytes, file.mimeType(), userId)));
        }
        return ReceiptLineStitcher.stitch(parts);
    }

    private void savePhotoOrder(long receiptId, List<Long> fileIds) {
        for (int index = 0; index < fileIds.size(); index++) {
            var row = new ReceiptFileEntity();
            row.setReceiptId(receiptId);
            row.setFileId(fileIds.get(index));
            row.setSortOrder(index);
            receiptFileRepository.save(row);
        }
    }

    private static List<Long> validatePhotos(List<Long> fileIds) {
        if (fileIds == null || fileIds.isEmpty()) {
            throw new DomainException(ErrorCode.VALIDATION_ERROR, "Добавьте хотя бы одно фото чека");
        }
        if (fileIds.size() > ReceiptLineStitcher.MAX_PHOTOS) {
            throw new DomainException(ErrorCode.VALIDATION_ERROR, "Можно загрузить не больше 5 фото одного чека");
        }
        if (new HashSet<>(fileIds).size() != fileIds.size()) {
            throw new DomainException(ErrorCode.VALIDATION_ERROR, "Одно и то же фото указано дважды");
        }
        return List.copyOf(fileIds);
    }

    private byte[] readBytes(long fileId, long userId) {
        try (var stream = fileService.getContent(fileId, userId, false)) {
            return stream.readAllBytes();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read receipt file", ex);
        }
    }

    private MlReceiptResponse resolveRecognition(String imageSha256, byte[] imageBytes, String mimeType, long userId) {
        var cached = receiptRepository.findFirstByImageSha256AndStatusAndMlRawJsonIsNotNullOrderByIdDesc(
                imageSha256, ReceiptStatus.PROCESSED);
        if (cached.isPresent()) {
            try {
                return objectMapper.readValue(cached.get().getMlRawJson(), MlReceiptResponse.class);
            } catch (Exception ex) {
                // Повреждённый кэш не мешает новому запросу к модели.
            }
        }
        receiptParseAccess.recordModelCall(userId);
        return mlServiceClient.recognize(imageBytes, mimeType);
    }

    private static long toKopecks(double rubles) {
        return BigDecimal.valueOf(rubles)
                .movePointRight(2)
                .setScale(0, RoundingMode.HALF_UP)
                .longValue();
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static boolean isTips(String name) {
        if (name == null) {
            return false;
        }
        String lower = name.toLowerCase();
        return lower.contains("tips") || lower.contains("чаевые") || lower.contains("service");
    }

    private void requireDraft(long eventId) {
        if (eventAccessPort.getStatus(eventId) != EventStatus.DRAFT) {
            throw new skinemsya.vse.ru.events.domain.exception.EventNotDraftException();
        }
    }

    private Receipt toDomain(ReceiptEntity entity) {
        return new Receipt(
                entity.getId(),
                entity.getEventId(),
                entity.getFileId(),
                entity.getStatus(),
                entity.getCreatedAt(),
                entity.getTotalKopecks(),
                entity.getItemsSumKopecks(),
                !entity.isSumWarningDismissed()
                        && Receipt.sumMismatch(entity.getTotalKopecks(), entity.getItemsSumKopecks()),
                fileIdsOf(entity),
                entity.getPaidByUserId());
    }

    private List<Long> fileIdsOf(ReceiptEntity entity) {
        List<Long> fileIds = receiptFileRepository.findByReceiptIdOrderBySortOrderAsc(entity.getId()).stream()
                .map(ReceiptFileEntity::getFileId)
                .toList();
        if (fileIds.isEmpty() && entity.getFileId() != null) {
            return List.of(entity.getFileId());
        }
        return fileIds;
    }
}
