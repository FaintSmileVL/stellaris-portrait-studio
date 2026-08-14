package org.stellaris.portraitstudio.core.ops;

import org.stellaris.portraitstudio.core.img.Cutout;
import org.stellaris.portraitstudio.core.img.Images;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Готовит портреты из листов с рисунками: снимает ровный фон и вырезает каждую фигуру отдельно.
 * <p>
 * Работает только с однотонным фоном — таким, какой бывает у артов на белом или бежевом листе.
 * Сцену с нарисованным задником так не разобрать, и утилита честно об этом скажет: если фон
 * занимает слишком малую долю листа, лист пропускается.
 */
public class SheetCutter {
    /** Если фоном оказалось меньше этой доли листа, значит фон не однотонный — не наш случай. */
    private static final double MIN_BACKGROUND = 0.15;

    private final Path sourceDir;
    private final Path targetDir;

    public SheetCutter(Path sourceDir, Path targetDir) {
        this.sourceDir = sourceDir;
        this.targetDir = targetDir;
    }

    public ChangeSet plan(double minPart) throws IOException {
        ChangeSet changeSet = new ChangeSet("Вырезание портретов из листов");
        List<Path> sheets = Images.listImages(sourceDir);
        if (sheets.isEmpty()) {
            changeSet.note("В папке нет картинок поддерживаемых форматов");
            return changeSet;
        }

        int cut = 0;
        int skipped = 0;
        for (Path sheet : sheets) {
            BufferedImage image;
            try {
                image = Images.read(sheet);
            } catch (IOException broken) {
                skipped++;
                continue;
            }
            BufferedImage transparent = Cutout.removeBackground(image, Cutout.backgroundOf(image),
                    Cutout.TOLERANCE);
            if (background(transparent) < MIN_BACKGROUND) {
                changeSet.note("Пропущен, фон не однотонный: " + sheet.getFileName());
                skipped++;
                continue;
            }
            List<BufferedImage> parts = Cutout.parts(transparent, minPart);
            if (parts.isEmpty()) {
                changeSet.note("Ничего не нашлось: " + sheet.getFileName());
                skipped++;
                continue;
            }
            String base = sheet.getFileName().toString().replaceFirst("\\.[^.]+$", "");
            for (int at = 0; at < parts.size(); at++) {
                String name = parts.size() == 1 ? base + ".png"
                        : String.format(Locale.ROOT, "%s_%02d.png", base, at);
                changeSet.add(Change.picture(targetDir.resolve(name), parts.get(at)));
                cut++;
            }
        }

        changeSet.note("Листов разобрано: " + (sheets.size() - skipped) + " из " + sheets.size());
        changeSet.note("Портретов вырезано: " + cut);
        return changeSet;
    }

    /** Какая доля листа оказалась прозрачной — по ней видно, был ли фон однотонным. */
    private static double background(BufferedImage cut) {
        long clear = 0;
        for (int y = 0; y < cut.getHeight(); y++) {
            for (int x = 0; x < cut.getWidth(); x++) {
                clear += (cut.getRGB(x, y) >>> 24) == 0 ? 1 : 0;
            }
        }
        return (double) clear / ((long) cut.getWidth() * cut.getHeight());
    }
}
