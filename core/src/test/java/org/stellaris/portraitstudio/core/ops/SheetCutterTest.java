package org.stellaris.portraitstudio.core.ops;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SheetCutterTest {
    @Test
    void разбираетПапкуЛистовИЗаписываетОтмеченное(@TempDir Path dir) throws IOException {
        Path sheets = Files.createDirectories(dir.resolve("art"));
        Path target = dir.resolve("cut");
        write(sheets.resolve("pair.png"), 400, 200, graphics -> {
            graphics.setColor(Color.RED);
            graphics.fillOval(20, 40, 120, 120);
            graphics.setColor(Color.BLUE);
            graphics.fillOval(240, 40, 120, 120);
        });
        // пёстрый задник во весь лист: снимать нечего, такой рисунок разобрать нельзя
        write(sheets.resolve("scene.png"), 200, 200, graphics -> {
            java.util.Random colours = new java.util.Random(7);
            for (int y = 0; y < 200; y += 4) {
                for (int x = 0; x < 200; x += 4) {
                    graphics.setColor(new Color(colours.nextInt(0xFFFFFF)));
                    graphics.fillRect(x, y, 4, 4);
                }
            }
        });

        SheetCutter cutter = new SheetCutter(sheets, target);
        List<SheetCutter.Sheet> parsed = cutter.cut(SheetCutter.AUTO, 0.02);

        assertEquals(2, parsed.size());
        SheetCutter.Sheet pair = parsed.stream()
                .filter(sheet -> sheet.file.getFileName().toString().equals("pair.png"))
                .findFirst().orElse(null);
        assertNotNull(pair);
        assertNull(pair.skipped);
        assertEquals(List.of("pair_00.png", "pair_01.png"),
                pair.pieces.stream().map(piece -> piece.name).toList());

        SheetCutter.Sheet scene = parsed.stream()
                .filter(sheet -> sheet.file.getFileName().toString().equals("scene.png"))
                .findFirst().orElse(null);
        assertNotNull(scene);
        assertEquals(SheetCutter.BACKGROUND, scene.skipped, "лист со сценой разобрать нельзя");

        ChangeSet plan = cutter.plan(parsed, List.of("pair_01.png"));
        assertEquals(1, plan.changes().size(), "записывается только отмеченное");
        assertEquals(target.resolve("pair_01.png"), plan.changes().get(0).target());
        assertNotNull(plan.changes().get(0).picture(), "картинка идёт из памяти, файла у неё нет");
        assertTrue(plan.notes().stream().anyMatch(note -> note.contains("фон не однотонный")),
                "про пропущенный лист сказано в примечаниях");
    }

    /** Разбор папки параллельный, и ускорению запрещено трогать порядок: на нём нумерация. */
    @Test
    void параллельныйРазборДаётТотЖеПорядокЧтоПоследовательный(@TempDir Path dir) throws IOException {
        Path sheets = Files.createDirectories(dir.resolve("art"));
        for (int at = 0; at < 12; at++) {
            int figures = 1 + at % 3;
            int x = at;
            write(sheets.resolve(String.format("sheet_%02d.png", at)), 420, 160, graphics -> {
                for (int f = 0; f < figures; f++) {
                    graphics.setColor(new Color(40 + x * 15, 80, 200 - f * 40));
                    graphics.fillOval(20 + f * 140, 30, 90, 90);
                }
            });
        }
        SheetCutter cutter = new SheetCutter(sheets, dir.resolve("cut"));

        List<String> sequential = new ArrayList<>();
        for (Path file : org.stellaris.portraitstudio.core.img.Images.listImages(sheets)) {
            SheetCutter.cut(file, SheetCutter.AUTO, 0.02, true).pieces
                    .forEach(piece -> sequential.add(piece.name));
        }
        for (int repeat = 0; repeat < 3; repeat++) {
            List<String> parallel = new ArrayList<>();
            for (SheetCutter.Sheet sheet : cutter.cut(SheetCutter.AUTO, 0.02, true)) {
                sheet.pieces.forEach(piece -> parallel.add(piece.name));
            }
            assertEquals(sequential, parallel, "повтор " + repeat);
        }
    }

    private static void write(Path file, int width, int height,
                              java.util.function.Consumer<Graphics2D> draw) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, width, height);
        draw.accept(graphics);
        graphics.dispose();
        ImageIO.write(image, "png", file.toFile());
    }
}
