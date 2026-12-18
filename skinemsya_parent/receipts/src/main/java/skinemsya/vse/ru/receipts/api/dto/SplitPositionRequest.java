package skinemsya.vse.ru.receipts.api.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record SplitPositionRequest(@NotNull @Min(2) Integer shareCount) {}
