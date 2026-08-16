package org.stellaris.portraitstudio.core.ops;

import org.stellaris.portraitstudio.core.img.Cutout;
import org.stellaris.portraitstudio.core.img.Images;
import org.stellaris.portraitstudio.core.img.Models;
import org.stellaris.portraitstudio.core.img.Segmenter;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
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
    private static final String TITLE = "Вырезание портретов из листов";
    /** Если фоном оказалось меньше этой доли листа, значит фон не однотонный — не наш случай. */
    private static final double MIN_BACKGROUND = 0.15;
    /** Подобрать допуск по самому листу. */
    public static final int AUTO = 0;
    /** Насколько уверенной должна быть нейросеть, чтобы пиксель остался фигурой. */
    private static final int NEURAL_CUT = 40;

    /** Почему лист не разобран — код, чтобы интерфейс сказал это на своём языке. */
    public static final String UNREADABLE = "unreadable";
    public static final String BACKGROUND = "background";
    public static final String EMPTY = "empty";

    /** Разобранный лист: вырезанные фигуры либо причина, по которой ничего не вышло. */
    public static class Sheet {
        public final Path file;
        public final String skipped;
        public final int tolerance;
        public final List<Piece> pieces;

        Sheet(Path file, String skipped, int tolerance, List<Piece> pieces) {
            this.file = file;
            this.skipped = skipped;
            this.tolerance = tolerance;
            this.pieces = pieces;
        }
    }

    /** Одна вырезанная фигура: имя будущего файла, картинка и место, откуда её взяли. */
    public static class Piece {
        public final String name;
        /** Лист и смещение в нём: по ним правка возвращает стёртое обратно. */
        public final Path sheet;
        /** Правка обрезает поля, и смещение съезжает вместе с ними. */
        public int x;
        public int y;
        public BufferedImage image;

        Piece(String name, BufferedImage image, Path sheet, int x, int y) {
            this.name = name;
            this.image = image;
            this.sheet = sheet;
            this.x = x;
            this.y = y;
        }
    }

    private final Path sourceDir;
    private final Path targetDir;

    public SheetCutter(Path sourceDir, Path targetDir) {
        this.sourceDir = sourceDir;
        this.targetDir = targetDir;
    }

    /** Разбирает все листы папки, ничего не записывая: интерфейсу это нужно для предпросмотра. */
    public List<Sheet> cut(int tolerance, double minPart) throws IOException {
        return cut(tolerance, minPart, true);
    }

    public List<Sheet> cut(int tolerance, double minPart, boolean holes) throws IOException {
        return cut(tolerance, minPart, holes, false);
    }

    /**
     * @param neural разбирать нейросетью вместо цвета фона. Модель поднимается один раз на всю
     *               папку: подъём стоит секунды и сотни мегабайт памяти
     */
    public List<Sheet> cut(int tolerance, double minPart, boolean holes, boolean neural)
            throws IOException {
        List<Path> files = Images.listImages(sourceDir);
        if (!neural) {
            // листы независимы, а cut(Path, …) статичен и общего не трогает — раздаём по ядрам.
            // collect сохраняет порядок обхода, и он же алфавитный: на нём держится нумерация
            return files.parallelStream()
                    .map(file -> cut(file, tolerance, minPart, holes))
                    .collect(java.util.stream.Collectors.toList());
        }
        // нейросеть — по одному: сессия модели одна, и каждый проход держит буфер 3×1024×1024
        List<Sheet> sheets = new ArrayList<>();
        try (Segmenter segmenter = new Segmenter(Models.runtime(), Models.model())) {
            for (Path file : files) {
                sheets.add(cutByModel(file, segmenter, minPart));
            }
        }
        return sheets;
    }

    /** Разбор нейросетью: она выдаёт саму фигуру, а делить лист на куски мы умеем и так. */
    public static Sheet cutByModel(Path file, Segmenter segmenter, double minPart) {
        BufferedImage image;
        try {
            image = Images.read(file);
        } catch (IOException | RuntimeException broken) {
            return new Sheet(file, UNREADABLE, 0, List.of());
        }
        BufferedImage transparent;
        try {
            transparent = segmenter.cut(image, NEURAL_CUT);
        } catch (IOException failed) {
            return new Sheet(file, UNREADABLE, 0, List.of());
        }
        List<Cutout.Part> parts = Cutout.parts(transparent, minPart);
        if (parts.isEmpty()) {
            return new Sheet(file, EMPTY, 0, List.of());
        }
        return new Sheet(file, null, 0, name(file, parts));
    }

    public static Sheet cut(Path file, int tolerance, double minPart) {
        return cut(file, tolerance, minPart, true);
    }

    /**
     * Разбирает один лист. Нечитаемый файл — это не повод бросать всю папку.
     *
     * @param holes убирать ли фон в просветах рисунка: между щупальцами, внутри крыла, между ног
     */
    public static Sheet cut(Path file, int tolerance, double minPart, boolean holes) {
        BufferedImage image;
        try {
            image = Images.read(file);
        } catch (IOException | RuntimeException broken) {
            return new Sheet(file, UNREADABLE, 0, List.of());
        }
        int[] field = Cutout.backgroundField(image);
        int used = tolerance == AUTO ? Cutout.toleranceOf(image, field) : tolerance;
        BufferedImage transparent = tolerance == AUTO
                ? Cutout.strip(image, holes) : Cutout.removeBackground(image, field, used, holes);
        // допуск, названный вручную, не подменяем: его называют как раз тогда, когда нужна тонкая
        // резка, и молча заменить четвёрку на тридцатку значило бы сделать ровно обратное
        if (background(transparent) < MIN_BACKGROUND) {
            return new Sheet(file, BACKGROUND, used, List.of());
        }
        List<Cutout.Part> parts = Cutout.parts(transparent, minPart);
        if (parts.isEmpty()) {
            return new Sheet(file, EMPTY, used, List.of());
        }

        return new Sheet(file, null, used, name(file, parts));
    }

    /** Фигура, собранная не разбором листа, а правкой: отделённый персонаж, часть слипшейся пары. */
    public static Piece piece(String name, BufferedImage image, Path sheet, int x, int y) {
        return new Piece(name, image, sheet, x, y);
    }

    /** Имена по листу: одна фигура — имя листа, несколько — с номером. */
    private static List<Piece> name(Path file, List<Cutout.Part> parts) {
        String base = file.getFileName().toString().replaceFirst("\\.[^.]+$", "");
        List<Piece> pieces = new ArrayList<>();
        for (int at = 0; at < parts.size(); at++) {
            String name = parts.size() == 1 ? base + ".png"
                    : String.format(Locale.ROOT, "%s_%02d.png", base, at);
            Cutout.Part part = parts.get(at);
            pieces.add(new Piece(name, part.image, file, part.x, part.y));
        }
        return pieces;
    }

    /** Что записать: только отмеченные фигуры, если список задан, иначе все. */
    public ChangeSet plan(List<Sheet> sheets, Collection<String> chosen) {
        ChangeSet changeSet = new ChangeSet(TITLE);
        if (sheets.isEmpty()) {
            changeSet.note("В папке нет картинок поддерживаемых форматов");
            return changeSet;
        }
        int cut = 0;
        int skipped = 0;
        for (Sheet sheet : sheets) {
            if (sheet.skipped != null) {
                changeSet.note(reason(sheet.skipped) + ": " + sheet.file.getFileName());
                skipped++;
                continue;
            }
            for (Piece piece : sheet.pieces) {
                if (chosen == null || chosen.contains(piece.name)) {
                    changeSet.add(Change.picture(targetDir.resolve(piece.name), piece.image));
                    cut++;
                }
            }
        }
        changeSet.note("Листов разобрано: " + (sheets.size() - skipped) + " из " + sheets.size());
        changeSet.note("Портретов вырезано: " + cut);
        return changeSet;
    }

    /** Записать готовые фигуры: интерфейс отбирает их поштучно и разбирает листы по одному. */
    public static ChangeSet plan(Collection<Piece> pieces, Path targetDir) {
        ChangeSet changeSet = new ChangeSet(TITLE);
        for (Piece piece : pieces) {
            changeSet.add(Change.picture(targetDir.resolve(piece.name), piece.image));
        }
        changeSet.note("Портретов вырезано: " + pieces.size());
        return changeSet;
    }

    /** Разобрать папку и записать всё, что нашлось, — путь командной строки. */
    public ChangeSet plan(double minPart, boolean holes) throws IOException {
        return plan(minPart, holes, false);
    }

    public ChangeSet plan(double minPart, boolean holes, boolean neural) throws IOException {
        return plan(cut(AUTO, minPart, holes, neural), null);
    }

    private static String reason(String skipped) {
        switch (skipped) {
            case BACKGROUND:
                return "Пропущен, фон не однотонный";
            case EMPTY:
                return "Ничего не нашлось";
            default:
                return "Не удалось прочитать";
        }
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
