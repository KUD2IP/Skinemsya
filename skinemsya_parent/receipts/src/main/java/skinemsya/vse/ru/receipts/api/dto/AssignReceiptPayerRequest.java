package skinemsya.vse.ru.receipts.api.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record AssignReceiptPayerRequest(@NotNull @Positive Long payerId) {}
