package skinemsya.vse.ru.integrations.domain;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Склеивает фото одного длинного чека: выбрасывает перекрытие соседних кадров
 * и объединяет одинаковые позиции.
 */
public final class ReceiptLineStitcher {

    public static final int MAX_PHOTOS = 5;

    private static final double PRICE_TOLERANCE_RUB = 1.0;
    private static final double QUANTITY_TOLERANCE = 0.01;

    private ReceiptLineStitcher() {}

    public static MlReceiptResponse stitch(List<MlReceiptResponse> parts) {
        if (parts == null || parts.isEmpty()) {
            return new MlReceiptResponse(null, null, null, "RUB", List.of(), 0.0, List.of());
        }

        List<List<MlReceiptItem>> photos = new ArrayList<>();
        Double total = null;
        String merchant = null;
        String date = null;
        Double confidence = null;
        for (MlReceiptResponse part : parts) {
            if (part == null) {
                photos.add(List.of());
                continue;
            }
            photos.add(clean(part.items()));
            if (part.total() != null && part.total() > 0) {
                total = part.total();
            }
            if (part.merchant() != null && !part.merchant().isBlank()) {
                merchant = part.merchant();
            }
            if (part.date() != null && !part.date().isBlank()) {
                date = part.date();
            }
            confidence = minConfidence(confidence, part.confidence());
        }

        List<MlReceiptItem> stitched = new ArrayList<>(photos.get(0));
        for (int index = 1; index < photos.size(); index++) {
            List<MlReceiptItem> next = photos.get(index);
            int overlap = overlapLength(photos.get(index - 1), next);
            stitched.addAll(next.subList(overlap, next.size()));
        }

        return new MlReceiptResponse(
                merchant,
                date,
                total,
                "RUB",
                mergeSameNames(stitched),
                confidence == null ? Double.valueOf(0.0) : confidence,
                List.of());
    }

    static int overlapLength(List<MlReceiptItem> previous, List<MlReceiptItem> next) {
        int max = Math.min(previous.size(), next.size());
        int best = 0;
        for (int length = 1; length <= max; length++) {
            if (suffixMatchesPrefix(previous, next, length)) {
                best = length;
            }
        }
        return best;
    }

    private static boolean suffixMatchesPrefix(List<MlReceiptItem> previous, List<MlReceiptItem> next, int length) {
        for (int offset = 0; offset < length; offset++) {
            MlReceiptItem tail = previous.get(previous.size() - length + offset);
            if (!sameLine(tail, next.get(offset))) {
                return false;
            }
        }
        return true;
    }

    static boolean sameLine(MlReceiptItem left, MlReceiptItem right) {
        if (!normalize(left.name()).equals(normalize(right.name()))) {
            return false;
        }
        if (Math.abs(left.quantity() - right.quantity()) > QUANTITY_TOLERANCE) {
            return false;
        }
        return Math.abs(left.totalPrice() - right.totalPrice()) <= PRICE_TOLERANCE_RUB;
    }

    static String normalize(String name) {
        if (name == null) {
            return "";
        }
        return name.trim().toLowerCase(Locale.ROOT).replace('ё', 'е').replaceAll("\\s+", " ");
    }

    static List<MlReceiptItem> mergeSameNames(List<MlReceiptItem> items) {
        Map<String, MlReceiptItem> merged = new LinkedHashMap<>();
        for (MlReceiptItem item : items) {
            String key = normalize(item.name());
            if (key.isEmpty()) {
                continue;
            }
            MlReceiptItem existing = merged.get(key);
            if (existing == null) {
                merged.put(key, item);
                continue;
            }
            double quantity = existing.quantity() + item.quantity();
            double totalPrice = existing.totalPrice() + item.totalPrice();
            Double unitPrice = quantity > 0 ? totalPrice / quantity : null;
            Double confidence = minConfidence(existing.confidence(), item.confidence());
            merged.put(key, new MlReceiptItem(existing.name(), quantity, unitPrice, totalPrice, confidence, true));
        }
        return List.copyOf(merged.values());
    }

    private static List<MlReceiptItem> clean(List<MlReceiptItem> items) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        List<MlReceiptItem> cleaned = new ArrayList<>();
        for (MlReceiptItem item : items) {
            if (item == null || item.name() == null || item.name().isBlank() || item.quantity() <= 0) {
                continue;
            }
            cleaned.add(item);
        }
        return cleaned;
    }

    private static Double minConfidence(Double left, Double right) {
        if (left == null || right == null) {
            return left == null ? right : left;
        }
        return Math.min(left, right);
    }
}
