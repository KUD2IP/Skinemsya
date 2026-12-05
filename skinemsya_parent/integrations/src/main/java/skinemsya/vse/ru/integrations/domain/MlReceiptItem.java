package skinemsya.vse.ru.integrations.domain;

import com.fasterxml.jackson.annotation.JsonProperty;

public record MlReceiptItem(
        String name,
        double quantity,
        @JsonProperty("unit_price") Double unitPrice,
        @JsonProperty("total_price") double totalPrice,
        Double confidence,
        Boolean merged) {

    public MlReceiptItem(String name, double quantity, Double unitPrice, double totalPrice, Double confidence) {
        this(name, quantity, unitPrice, totalPrice, confidence, null);
    }

    /** Несколько одинаковых строк чека сложены в одну позицию. */
    public boolean linesMerged() {
        return Boolean.TRUE.equals(merged);
    }
}
