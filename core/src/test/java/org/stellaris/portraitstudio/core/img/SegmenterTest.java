package org.stellaris.portraitstudio.core.img;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Нейросеть подключена через рефлексию — иначе рантайм пришлось бы вкомпилировать в сборку и
 * возить в каждом релизе. Компилятор такую связь не проверяет, поэтому её проверяем здесь.
 * <p>
 * Модель весит сотни мегабайт и лежит у пользователя, а не в репозитории: если её нет, проверять
 * нечего и тест отступает.
 */
class SegmenterTest {
    @Test
    void считаетКартуФигурыЕслиМодельСкачана() throws IOException {
        assumeTrue(Models.ready(), "нейросеть не скачана: model --download");

        BufferedImage sheet = new BufferedImage(300, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = sheet.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, 300, 200);
        graphics.setColor(new Color(0x8844AA));
        graphics.fillOval(90, 40, 120, 120);
        graphics.dispose();

        try (Segmenter segmenter = new Segmenter(Models.runtime(), Models.model())) {
            int[] mask = segmenter.mask(sheet);

            assertEquals(300 * 200, mask.length, "карта размером с картинку");
            for (int weight : mask) {
                assertTrue(weight >= 0 && weight <= 255, "вес пикселя лежит в 0..255");
            }
            BufferedImage cut = segmenter.cut(sheet, 40);
            assertEquals(300, cut.getWidth());
            assertEquals(0, cut.getRGB(2, 2) >>> 24, "угол листа фигурой не считается");
        }
    }

    /** Повторный проход должен добавляться к правкам, а не отменять их: стёртое не воскресает. */
    @Test
    void уточнениеНеВозвращаетУбранное() throws IOException {
        assumeTrue(Models.ready(), "нейросеть не скачана: model --download");

        BufferedImage figure = new BufferedImage(300, 200, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = figure.createGraphics();
        graphics.setColor(new Color(0x8844AA));
        graphics.fillOval(90, 40, 120, 120);
        graphics.dispose();

        try (Segmenter segmenter = new Segmenter(Models.runtime(), Models.model())) {
            BufferedImage refined = segmenter.refine(figure, 40);

            for (int y = 0; y < 200; y++) {
                for (int x = 0; x < 300; x++) {
                    if ((figure.getRGB(x, y) >>> 24) == 0) {
                        assertEquals(0, refined.getRGB(x, y) >>> 24,
                                "прозрачное осталось прозрачным в точке " + x + "," + y);
                    }
                }
            }
        }
    }

    @Test
    void знаетКудаКластьМодель() {
        assertTrue(Models.home().toString().contains("stellaris-portrait-studio"),
                "модель лежит в своей папке данных, а не вперемешку с чужими");
        assertEquals("isnet-anime.onnx", Models.model().getFileName().toString());
    }
}
