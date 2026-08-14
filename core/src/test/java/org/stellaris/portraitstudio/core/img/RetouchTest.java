package org.stellaris.portraitstudio.core.img;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RetouchTest {
    @Test
    void убираетТолькоТоПятноПоКоторомуЩёлкнули() {
        BufferedImage figure = figure();

        BufferedImage fixed = Retouch.erase(figure, 210, 20, Retouch.TOLERANCE);

        assertEquals(0, fixed.getRGB(210, 20) >>> 24, "пятно, по которому щёлкнули, убрано");
        assertEquals(255, fixed.getRGB(60, 60) >>> 24, "фигура на месте");
    }

    @Test
    void оставляетТолькоВыбраннуюФигуру() {
        BufferedImage figure = figure();

        BufferedImage kept = Retouch.trim(Retouch.keep(figure, 60, 60));

        assertEquals(101, kept.getWidth(), "картинка обрезана по оставшейся фигуре");
        assertEquals(255, kept.getRGB(50, 50) >>> 24);
    }

    @Test
    void возвращаетСрезанноеСЛиста() {
        BufferedImage sheet = new BufferedImage(300, 100, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = sheet.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, 300, 100);
        graphics.setColor(Color.RED);
        graphics.fillRect(10, 10, 80, 80);
        graphics.setColor(new Color(0xC8C8C8));          // светлая деталь, которую съела заливка
        graphics.fillRect(90, 30, 40, 40);
        graphics.dispose();

        BufferedImage cut = new BufferedImage(140, 100, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 100; y++) {
            for (int x = 0; x < 140; x++) {
                if (x >= 10 && x < 90 && y >= 10 && y < 90) {
                    cut.setRGB(x, y, 0xFFFF0000);
                }
            }
        }

        BufferedImage back = Retouch.restore(cut, sheet, 0, 0, 100, 50, Retouch.TOLERANCE);

        assertEquals(255, back.getRGB(100, 50) >>> 24, "деталь вернулась с листа");
        assertEquals(0xC8C8C8, back.getRGB(100, 50) & 0xFFFFFF);
        assertEquals(0, back.getRGB(135, 95) >>> 24, "белый лист вокруг остался за кадром");
    }

    @Test
    void оставляетТолькоОбведённоеРамкой() {
        BufferedImage figure = figure();

        BufferedImage cropped = Retouch.trim(Retouch.crop(figure, 0, 0, 130, 120));

        assertEquals(101, cropped.getWidth(), "соседнее пятно за рамкой не попало в картинку");
        assertEquals(255, cropped.getRGB(50, 50) >>> 24);
    }

    @Test
    void стираетВсёВнутриРамки() {
        BufferedImage figure = figure();

        BufferedImage wiped = Retouch.wipe(figure, 190, 0, 70, 60);

        assertEquals(0, wiped.getRGB(210, 20) >>> 24, "пятно под рамкой стёрто");
        assertEquals(255, wiped.getRGB(60, 60) >>> 24, "фигура за рамкой цела");
    }

    /** Обводка нужна там, где рамка задевает соседа: линия идёт по контуру, а не по прямоугольнику. */
    @Test
    void оставляетТолькоОбведённоеОтРуки() {
        BufferedImage figure = figure();
        int[] around = {0, 0, 130, 0, 130, 120, 0, 120}; // вокруг левой фигуры

        BufferedImage kept = Retouch.trim(Retouch.lasso(figure, around, true));

        assertEquals(101, kept.getWidth(), "соседнее пятно осталось за обводкой");
        assertEquals(255, kept.getRGB(50, 50) >>> 24);
    }

    @Test
    void стираетОбведённоеКогдаПросятНаоборот() {
        BufferedImage figure = figure();
        int[] around = {190, 0, 250, 0, 250, 60, 190, 60};

        BufferedImage wiped = Retouch.lasso(figure, around, false);

        assertEquals(0, wiped.getRGB(210, 20) >>> 24, "обведённое пятно стёрто");
        assertEquals(255, wiped.getRGB(60, 60) >>> 24, "фигура за обводкой цела");
    }

    @Test
    void обрезаетПустыеПоля() {
        BufferedImage wide = new BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB);
        for (int y = 40; y < 60; y++) {
            for (int x = 30; x < 90; x++) {
                wide.setRGB(x, y, 0xFF00FF00);
            }
        }

        BufferedImage trimmed = Retouch.trim(wide);

        assertEquals(60, trimmed.getWidth());
        assertEquals(20, trimmed.getHeight());
        assertTrue((trimmed.getRGB(0, 0) >>> 24) != 0);
    }

    /** Фигура слева и отдельное пятно справа — как трава или подпись рядом с персонажем. */
    private static BufferedImage figure() {
        BufferedImage image = new BufferedImage(260, 120, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.RED);
        graphics.fillRect(10, 10, 101, 101);
        graphics.setColor(Color.BLUE);
        graphics.fillRect(200, 10, 40, 40);
        graphics.dispose();
        return image;
    }
}
