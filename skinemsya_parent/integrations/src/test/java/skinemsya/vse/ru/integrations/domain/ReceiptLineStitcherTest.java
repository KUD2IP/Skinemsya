package skinemsya.vse.ru.integrations.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class ReceiptLineStitcherTest {

    @Test
    void dropsOverlappingTailOfThePreviousPhoto() {
        var first = List.of(line("Суп", 1, 100), line("Картошка фри", 2, 200), line("Кола", 1, 150));
        var second = List.of(line("Картошка фри", 2, 200.4), line("Кола", 1, 150), line("Чай", 1, 80));

        var stitched = ReceiptLineStitcher.stitch(List.of(response(first, null), response(second, 530.0)));

        assertThat(stitched.items())
                .extracting(MlReceiptItem::name)
                .containsExactly("Суп", "Картошка фри", "Кола", "Чай");
        assertThat(stitched.total()).isEqualTo(530.0);
    }

    @Test
    void mergesSameDishIntoOneLine() {
        var photo = List.of(line("Картошка фри", 2, 200), line("картошка  фри", 2, 200));

        var stitched = ReceiptLineStitcher.stitch(List.of(response(photo, 400.0)));

        assertThat(stitched.items()).hasSize(1);
        assertThat(stitched.items().get(0).name()).isEqualTo("Картошка фри");
        assertThat(stitched.items().get(0).quantity()).isEqualTo(4);
        assertThat(stitched.items().get(0).totalPrice()).isEqualTo(400);
        assertThat(stitched.items().get(0).linesMerged()).isTrue();
    }

    @Test
    void keepsDifferentNamesApart() {
        var photo = List.of(line("Кола", 1, 100), line("Кола зеро", 1, 120));

        var stitched = ReceiptLineStitcher.stitch(List.of(response(photo, 220.0)));

        assertThat(stitched.items()).extracting(MlReceiptItem::name).containsExactly("Кола", "Кола зеро");
        assertThat(stitched.items()).allMatch(item -> !item.linesMerged());
    }

    @Test
    void usesTotalFromTheLastPhotoThatHasOne() {
        var stitched = ReceiptLineStitcher.stitch(
                List.of(response(List.of(line("Суп", 1, 100)), 100.0), response(List.of(line("Чай", 1, 50)), 150.0)));

        assertThat(stitched.total()).isEqualTo(150.0);
        assertThat(stitched.items()).extracting(MlReceiptItem::name).containsExactly("Суп", "Чай");
    }

    private static MlReceiptItem line(String name, double quantity, double total) {
        return new MlReceiptItem(name, quantity, quantity == 0 ? null : total / quantity, total, 0.9);
    }

    private static MlReceiptResponse response(List<MlReceiptItem> items, Double total) {
        return new MlReceiptResponse("Кафе", null, total, "RUB", items, 0.9, List.of());
    }
}
