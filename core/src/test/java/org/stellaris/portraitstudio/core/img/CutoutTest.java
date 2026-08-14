package org.stellaris.portraitstudio.core.img;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CutoutTest {
    @Test
    void разбираетЛистНаОтдельныеФигуры() {
        BufferedImage sheet = sheet(400, 200, graphics -> {
            graphics.setColor(Color.RED);
            graphics.fillOval(20, 40, 120, 120);
            graphics.setColor(Color.BLUE);
            graphics.fillOval(240, 40, 120, 120);
        });

        List<Cutout.Part> parts = Cutout.parts(
                Cutout.removeBackground(sheet, Cutout.backgroundOf(sheet), Cutout.TOLERANCE), 0.02);

        assertEquals(2, parts.size());
        for (Cutout.Part part : parts) {
            BufferedImage picture = part.image;
            assertTrue(Math.abs(picture.getWidth() - 120) <= 2, "фигура обрезана по своим краям");
            assertEquals(0, picture.getRGB(0, 0) >>> 24, "угол вырезанного круга прозрачен");
            assertEquals(255, picture.getRGB(picture.getWidth() / 2, picture.getHeight() / 2) >>> 24);
            assertTrue(part.y >= 38 && part.y <= 42, "фигура помнит, откуда её взяли");
        }
    }

    @Test
    void неСчитаетФигуройВставленноеВЛистФото() {
        BufferedImage sheet = sheet(400, 200, graphics -> {
            graphics.setColor(Color.DARK_GRAY);
            graphics.fillRect(20, 20, 160, 160);         // плотный прямоугольник — это фото
            graphics.setColor(Color.RED);
            graphics.fillOval(240, 40, 120, 120);
        });

        List<Cutout.Part> parts = Cutout.parts(
                Cutout.removeBackground(sheet, Cutout.backgroundOf(sheet), Cutout.TOLERANCE), 0.02);

        assertEquals(1, parts.size());
        assertTrue(Math.abs(parts.get(0).image.getWidth() - 120) <= 2);
    }

    @Test
    void оставляетСветлыеМестаВнутриФигуры() {
        BufferedImage sheet = sheet(200, 200, graphics -> {
            graphics.setColor(Color.BLACK);
            graphics.fillOval(20, 20, 160, 160);
            graphics.setColor(Color.WHITE);
            graphics.fillOval(80, 80, 40, 40);           // белое пятно того же цвета, что и лист
        });

        BufferedImage cut = Cutout.removeBackground(sheet, Cutout.backgroundOf(sheet), Cutout.TOLERANCE);

        assertEquals(255, cut.getRGB(100, 100) >>> 24, "заливка не проходит сквозь контур");
        assertEquals(0, cut.getRGB(2, 2) >>> 24, "а снаружи фон снят");
    }

    /** Край фигуры сглажен, и полуфоновые пиксели контура должны стать полупрозрачными. */
    @Test
    void смягчаетКрайВместоСветлойКаймы() {
        BufferedImage sheet = sheet(200, 200, graphics -> {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setColor(Color.BLACK);
            graphics.fillOval(20, 20, 160, 160);
        });

        BufferedImage cut = Cutout.removeBackground(sheet, Cutout.backgroundOf(sheet), Cutout.TOLERANCE);

        int soft = 0;
        for (int y = 0; y < cut.getHeight(); y++) {
            for (int x = 0; x < cut.getWidth(); x++) {
                int alpha = cut.getRGB(x, y) >>> 24;
                soft += alpha > 0 && alpha < 255 ? 1 : 0;
            }
        }
        assertTrue(soft > 0, "у сглаженного края есть полупрозрачные пиксели");
    }

    private static BufferedImage sheet(int width, int height, java.util.function.Consumer<Graphics2D> draw) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, width, height);
        draw.accept(graphics);
        graphics.dispose();
        return image;
    }
}
