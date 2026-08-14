package org.stellaris.portraitstudio.core.img;

import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;

/**
 * Снимает ровный фон и разбирает лист на отдельные фигуры.
 * <p>
 * Портреты для мода рисуют на однотонном листе, часто по нескольку на одном: две позы персонажа,
 * рядом гриб, веточки, подпись художника. Фон убирается заливкой от краёв — внутренние белые места
 * (рубашка, блики) она не трогает, потому что не проходит сквозь контур. Дальше то, что осталось,
 * делится на связные куски, и каждый крупный кусок становится отдельной картинкой.
 */
public final class Cutout {
    /** Насколько цвет может отличаться от фонового и всё ещё считаться фоном. */
    public static final int TOLERANCE = 30;
    /** Куски мельче этой доли листа — подписи, точки, брызги: в портреты они не годятся. */
    public static final double MIN_PART = 0.02;
    /** Ниже этого допуска не опускаемся: даже у ровного листа края фигур слегка размыты. */
    private static final int MIN_TOLERANCE = 8;
    /** За этой границей отличия от фона пиксель уже полностью непрозрачен. */
    private static final int SOFT = 3;
    /** Ниже этой прозрачности край не опускаем: нулевая рвёт тонкие места фигуры на куски. */
    private static final int MIN_ALPHA = 16;
    /** Кусок, заполнивший свой прямоугольник плотнее, — не фигура, а вставленное фото. */
    private static final double BLOCK = 0.95;
    /** На сколько пикселей вглубь снимается полутон у границы фона. */
    private static final int CREEP = 5;
    /** Запертое внутри рисунка пятно фона снимается начиная с этой доли листа. */
    private static final double MIN_HOLE = 0.0004;
    /** Сколько слоёв фона снимаем: белые поля, под ними бумага, глубже уже сам рисунок. */
    private static final int LAYERS = 3;
    /** Столько снятого считаем достаточным, чтобы не искать следующий слой фона. */
    private static final double ENOUGH = 0.15;
    /** Соседи пикселя: по диагонали не ходим, иначе фигуры цепляются углами. */
    private static final int[][] STEPS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /** Отдельная фигура листа: сама картинка и место, откуда её взяли. */
    public static class Part {
        public final BufferedImage image;
        public final int x;
        public final int y;

        Part(BufferedImage image, int x, int y) {
            this.image = image;
            this.x = x;
            this.y = y;
        }
    }

    private Cutout() {
    }

    /** Фон определяем по углам: у листа с рисунком они почти всегда пустые. */
    public static int backgroundOf(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] corners = {
                image.getRGB(0, 0), image.getRGB(width - 1, 0),
                image.getRGB(0, height - 1), image.getRGB(width - 1, height - 1)
        };
        // берём цвет, который встретился в углах чаще прочих
        int best = corners[0];
        int bestCount = 0;
        for (int candidate : corners) {
            int count = 0;
            for (int other : corners) {
                count += close(candidate, other, TOLERANCE) ? 1 : 0;
            }
            if (count > bestCount) {
                bestCount = count;
                best = candidate;
            }
        }
        return best;
    }

    /**
     * Ожидаемый цвет фона в каждой точке листа. Ровный фон — редкость: художники кладут лёгкий
     * градиент, тень под фигурой, виньетку по углам. Один цвет для всего листа тогда либо съедает
     * фигуру там, где фон светлее, либо оставляет полосу пола там, где темнее. Поэтому по рамке
     * листа подбирается наклонная плоскость — этого хватает на плавный переход, а фигуры, которые
     * заходят на край, отсекаются вторым проходом без самых непохожих точек.
     */
    public static int[] backgroundField(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        int band = Math.max(1, Math.min(3, Math.min(width, height) / 2));
        List<int[]> border = new ArrayList<>();          // x, y, rgb
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (x < band || y < band || x >= width - band || y >= height - band) {
                    border.add(new int[]{x, y, image.getRGB(x, y)});
                }
            }
        }

        double[][] plane = fit(border, width, height);
        if (plane != null) {
            List<int[]> kept = trim(border, plane, width, height);
            double[][] refined = fit(kept, width, height);
            if (refined != null) {
                plane = refined;
            }
        }

        int[] field = new int[width * height];
        int flat = backgroundOf(image);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                field[y * width + x] = plane == null ? flat : colourAt(plane, x, y, width, height);
            }
        }
        return field;
    }

    /**
     * Подбирает допуск по самому листу. Общий допуск в 30 единиц — это много: белое платье или
     * светлые волосы отличаются от серого листа всего на два десятка, и заливка съедает их вместе
     * с фоном. Фон при этом почти не шумит, так что мерка берётся с него самого — по рамке в
     * несколько пикселей, а от фигур, заходящих на край, спасает четверть отброшенных значений.
     *
     * @return допуск от {@value MIN_TOLERANCE} до {@value TOLERANCE}
     */
    public static int toleranceOf(BufferedImage image, int[] field) {
        int width = image.getWidth();
        int height = image.getHeight();
        int band = Math.max(1, Math.min(3, Math.min(width, height) / 2));
        List<Integer> diffs = new ArrayList<>();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (x < band || y < band || x >= width - band || y >= height - band) {
                    diffs.add(distance(image.getRGB(x, y), field[y * width + x]));
                }
            }
        }
        diffs.sort(Comparator.naturalOrder());
        int noise = diffs.get(diffs.size() * 3 / 4);
        return Math.max(MIN_TOLERANCE, Math.min(TOLERANCE, noise * 2 + 6));
    }

    /** Наклонная плоскость для каждого канала: {@code значение = a + b·x + c·y}. */
    private static double[][] fit(List<int[]> points, int width, int height) {
        if (points.size() < 16) {
            return null;
        }
        double[][] plane = new double[3][];
        for (int channel = 0; channel < 3; channel++) {
            int shift = 16 - channel * 8;
            double n = points.size();
            double sx = 0, sy = 0, sxx = 0, sxy = 0, syy = 0, sv = 0, sxv = 0, syv = 0;
            for (int[] point : points) {
                double x = (double) point[0] / width;
                double y = (double) point[1] / height;
                double v = (point[2] >> shift) & 0xFF;
                sx += x;
                sy += y;
                sxx += x * x;
                sxy += x * y;
                syy += y * y;
                sv += v;
                sxv += x * v;
                syv += y * v;
            }
            double[] solved = solve(new double[][]{{n, sx, sy}, {sx, sxx, sxy}, {sy, sxy, syy}},
                    new double[]{sv, sxv, syv});
            if (solved == null) {
                return null;                             // точки на одной линии — плоскость не определить
            }
            plane[channel] = solved;
        }
        return plane;
    }

    /** Оставляет три четверти точек, ближайших к плоскости: остальное — зашедшая на край фигура. */
    private static List<int[]> trim(List<int[]> points, double[][] plane, int width, int height) {
        List<int[]> sorted = new ArrayList<>(points);
        sorted.sort(Comparator.comparingInt(point ->
                distance(point[2], colourAt(plane, point[0], point[1], width, height))));
        return sorted.subList(0, Math.max(16, sorted.size() * 3 / 4));
    }

    private static int colourAt(double[][] plane, int x, int y, int width, int height) {
        int rgb = 0;
        for (int channel = 0; channel < 3; channel++) {
            double[] line = plane[channel];
            double value = line[0] + line[1] * x / width + line[2] * y / height;
            rgb |= Math.max(0, Math.min(255, (int) Math.round(value))) << (16 - channel * 8);
        }
        return rgb;
    }

    /** Решение системы 3×3 по Крамеру: система маленькая, а зависимостей ради неё не хочется. */
    private static double[] solve(double[][] matrix, double[] right) {
        double determinant = determinant(matrix);
        if (Math.abs(determinant) < 1e-9) {
            return null;
        }
        double[] solved = new double[3];
        for (int column = 0; column < 3; column++) {
            double[][] replaced = new double[3][3];
            for (int row = 0; row < 3; row++) {
                replaced[row] = matrix[row].clone();
                replaced[row][column] = right[row];
            }
            solved[column] = determinant(replaced) / determinant;
        }
        return solved;
    }

    private static double determinant(double[][] m) {
        return m[0][0] * (m[1][1] * m[2][2] - m[1][2] * m[2][1])
                - m[0][1] * (m[1][0] * m[2][2] - m[1][2] * m[2][0])
                + m[0][2] * (m[1][0] * m[2][1] - m[1][1] * m[2][0]);
    }

    /**
     * @return копия с прозрачным фоном; исходник не меняется
     * <p>
     * Край фигуры нарисован со сглаживанием: пиксели контура наполовину состоят из цвета листа.
     * Они получают частичную прозрачность — тем большую, чем ближе к фону, иначе вокруг портрета
     * в игре видна светлая кайма.
     */
    public static BufferedImage removeBackground(BufferedImage image, int background, int tolerance) {
        int[] field = new int[image.getWidth() * image.getHeight()];
        java.util.Arrays.fill(field, background);
        return removeBackground(image, field, tolerance);
    }

    public static BufferedImage removeBackground(BufferedImage image, int[] field, int tolerance) {
        return removeBackground(image, field, tolerance, true);
    }

    /**
     * @param holes убирать ли фон в просветах рисунка. Обычно это нужно, но если фигура написана
     *              тем же цветом, что и лист — серая нога на сером фоне, — просветом окажется она
     *              сама, и тогда снятие лучше выключить
     */
    public static BufferedImage removeBackground(BufferedImage image, int[] field, int tolerance,
                                                 boolean holes) {
        boolean[] outside = new boolean[image.getWidth() * image.getHeight()];
        flood(image, outside, field, tolerance);
        if (holes) {
            pockets(image, outside, field, tolerance);
        }
        creep(image, outside, Math.min(TOLERANCE, tolerance * SOFT));
        return compose(image, outside, tolerance);
    }

    /**
     * Снимает фон сам, не спрашивая допуска, и повторяет по слоям.
     * <p>
     * Лист бывает составным: белые поля, внутри них бежевая бумага, и уже на ней рисунок. Один
     * проход снимет только поля — их цвет и найдётся по краю листа, — а бумага останется фоном
     * вокруг фигуры. Поэтому, если снятого оказалось мало, цвет измеряется заново по новой кромке
     * и снимается следующий слой. Слой берётся, только если кромка одноцветная: у фигуры она
     * пёстрая, и на ней очистка останавливается.
     */
    public static BufferedImage strip(BufferedImage image) {
        return strip(image, true);
    }

    /** @param holes убирать ли фон в просветах рисунка */
    public static BufferedImage strip(BufferedImage image, boolean holes) {
        int width = image.getWidth();
        int height = image.getHeight();
        boolean[] outside = new boolean[width * height];
        int[] field = backgroundField(image);
        int tolerance = toleranceOf(image, field);
        flood(image, outside, field, tolerance);
        if (holes) {
            pockets(image, outside, field, tolerance);
        }

        for (int layer = 1; layer < LAYERS && cleared(outside) < ENOUGH; layer++) {
            int[] rim = rim(image, outside, width, height);
            if (rim == null) {
                break;                                   // кромка пёстрая: дальше уже рисунок
            }
            int[] flat = new int[width * height];
            java.util.Arrays.fill(flat, rim[0]);
            int step = Math.max(MIN_TOLERANCE, Math.min(TOLERANCE, rim[1] * 2 + 6));
            boolean[] before = outside.clone();
            flood(image, outside, flat, step);
            if (holes) {
                pockets(image, outside, flat, step);
            }
            if (cleared(outside) - cleared(before) < MIN_HOLE) {
                break;                                   // слой ничего не дал, дальше и не даст
            }
            tolerance = step;
        }

        creep(image, outside, Math.min(TOLERANCE, tolerance * SOFT));
        return compose(image, outside, tolerance);
    }

    /** Заливка от краёв листа: фон — это то, что связано с краем и похоже на его цвет. */
    private static void flood(BufferedImage image, boolean[] outside, int[] field, int tolerance) {
        int width = image.getWidth();
        int height = image.getHeight();
        Deque<int[]> queue = new ArrayDeque<>();
        for (int x = 0; x < width; x++) {
            seed(image, outside, queue, x, 0, field, tolerance);
            seed(image, outside, queue, x, height - 1, field, tolerance);
        }
        for (int y = 0; y < height; y++) {
            seed(image, outside, queue, 0, y, field, tolerance);
            seed(image, outside, queue, width - 1, y, field, tolerance);
        }
        // снятое прошлым слоем — тоже край: следующий слой начинается от его кромки
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (outside[y * width + x]) {
                    queue.add(new int[]{x, y});
                }
            }
        }
        while (!queue.isEmpty()) {
            int[] point = queue.poll();
            for (int[] step : STEPS) {
                seed(image, outside, queue, point[0] + step[0], point[1] + step[1], field, tolerance);
            }
        }
    }

    /**
     * Цвет и разброс кромки — того, что осталось по границе снятого.
     *
     * @return {цвет, шум} или null, если кромка слишком пёстрая, чтобы считать её фоном
     */
    private static int[] rim(BufferedImage image, boolean[] outside, int width, int height) {
        List<Integer> colours = new ArrayList<>();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (!outside[y * width + x] && touchesBackground(outside, width, height, x, y)) {
                    colours.add(image.getRGB(x, y));
                }
            }
        }
        if (colours.size() < 64) {
            return null;
        }
        // за цвет кромки берём срединный по яркости: он устойчив к попавшим в кромку фигурам
        colours.sort(Comparator.comparingInt(rgb ->
                ((rgb >> 16) & 0xFF) + ((rgb >> 8) & 0xFF) + (rgb & 0xFF)));
        int middle = colours.get(colours.size() / 2);
        List<Integer> diffs = new ArrayList<>();
        for (int rgb : colours) {
            diffs.add(distance(rgb, middle));
        }
        diffs.sort(Comparator.naturalOrder());
        if (diffs.get(diffs.size() / 2) > TOLERANCE) {
            return null;                                 // половина кромки не похожа на свой же центр
        }
        return new int[]{middle, diffs.get(diffs.size() * 3 / 4)};
    }

    private static double cleared(boolean[] outside) {
        int clear = 0;
        for (boolean pixel : outside) {
            clear += pixel ? 1 : 0;
        }
        return (double) clear / outside.length;
    }

    /** Собирает картинку: снятое становится прозрачным, кромка — полупрозрачной. */
    private static BufferedImage compose(BufferedImage image, boolean[] outside, int tolerance) {
        int width = image.getWidth();
        int height = image.getHeight();
        BufferedImage cut = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (outside[y * width + x]) {
                    continue;                            // новая картинка и так пуста
                }
                int rgb = image.getRGB(x, y);
                // за фон здесь принимаем цвет соседа, который сняли: он и есть местный фон,
                // с каким бы слоем и градиентом мы ни имели дело
                int near = nearBackground(image, outside, width, height, x, y);
                int alpha = near == -1 ? 255 : edgeAlpha(rgb, near, tolerance);
                cut.setRGB(x, y, (alpha << 24) | (rgb & 0xFFFFFF));
            }
        }
        return cut;
    }

    private static int nearBackground(BufferedImage image, boolean[] outside,
                                      int width, int height, int x, int y) {
        for (int[] step : STEPS) {
            int nx = x + step[0];
            int ny = y + step[1];
            if (nx >= 0 && ny >= 0 && nx < width && ny < height && outside[ny * width + nx]) {
                return image.getRGB(nx, ny);
            }
        }
        return -1;
    }

    /**
     * Снимает фон, запертый внутри рисунка. Заливка от краёв до него не доходит: просвет между
     * щупальцами, промежуток внутри крыла, дырка между ног окружены рисунком со всех сторон. Такое
     * пятно узнаётся по цвету — оно и есть цвет листа, — а маленькие пятна остаются нетронутыми:
     * блик в глазу или белая пуговица того же цвета фигуре нужны.
     * <p>
     * Одного цвета мало: у чёрно-белого рисунка белого внутри фигуры не меньше, чем снаружи.
     * Поэтому смотрим ещё и на стенку. Просвет отделён от фона тем, что его окружает, — щупальцем,
     * перепонкой, ногой, — и стенка эта тонкая. Белое поле внутри фигуры так близко к фону не
     * подходит, и его мы не трогаем.
     */
    private static void pockets(BufferedImage image, boolean[] outside, int[] field, int tolerance) {
        int width = image.getWidth();
        int height = image.getHeight();
        int minHole = (int) Math.max(64, width * (long) height * MIN_HOLE);
        boolean[] seen = new boolean[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int start = y * width + x;
                if (outside[start] || seen[start] || !close(image.getRGB(x, y), field[start], tolerance)) {
                    continue;
                }
                List<Integer> pocket = new ArrayList<>();
                Deque<int[]> queue = new ArrayDeque<>();
                queue.add(new int[]{x, y});
                seen[start] = true;
                while (!queue.isEmpty()) {
                    int[] point = queue.poll();
                    pocket.add(point[1] * width + point[0]);
                    for (int[] step : STEPS) {
                        int nx = point[0] + step[0];
                        int ny = point[1] + step[1];
                        if (nx < 0 || ny < 0 || nx >= width || ny >= height) {
                            continue;
                        }
                        int next = ny * width + nx;
                        if (!outside[next] && !seen[next]
                                && close(image.getRGB(nx, ny), field[next], tolerance)) {
                            seen[next] = true;
                            queue.add(new int[]{nx, ny});
                        }
                    }
                }
                if (pocket.size() >= minHole && thinWall(outside, width, height, pocket)) {
                    pocket.forEach(at -> outside[at] = true);
                }
            }
        }
    }

    /**
     * Отдельные фигуры рисунка, крупные — первыми. Каждая обрезана по своим краям.
     * <p>
     * Делить по одному лишь касанию нельзя: между соседними фигурами на листе остаётся тень или
     * недоснятый градиент, и через такую перемычку в один кусок склеиваются двое персонажей.
     * Поэтому фигуры считаются по «ядру» — картинке, ужатой внутрь на несколько пикселей, где
     * перемычки уже разорваны. Затем ядра разрастаются обратно, и каждый спорный пиксель достаётся
     * тому ядру, до которого ближе.
     */
    public static List<Part> parts(BufferedImage cut, double minPart) {
        int width = cut.getWidth();
        int height = cut.getHeight();
        boolean[] solid = new boolean[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                solid[y * width + x] = (cut.getRGB(x, y) >>> 24) != 0;
            }
        }

        int reach = Math.max(2, Math.min(6, Math.min(width, height) / 300));
        int[] label = new int[width * height];
        List<int[]> boxes = new ArrayList<>();          // x0, y0, x1, y1, площадь
        markCores(shrink(solid, width, height, reach), label, boxes, width, height);
        grow(label, solid, boxes, width, height);

        double sheet = (double) width * height;
        List<int[]> kept = new ArrayList<>();
        for (int[] box : boxes) {
            double area = (double) (box[2] - box[0] + 1) * (box[3] - box[1] + 1);
            // плотно заполненный прямоугольник — это вставленное в лист фото или блок текста,
            // а не фигура: у нарисованного персонажа углы прямоугольника всегда пустые
            if (box[4] / sheet >= minPart && box[4] / area < BLOCK) {
                kept.add(box);
            }
        }
        kept.sort(Comparator.comparingInt((int[] box) -> box[4]).reversed());

        List<Part> parts = new ArrayList<>();
        for (int[] box : kept) {
            int mark = boxes.indexOf(box) + 1;
            int partWidth = box[2] - box[0] + 1;
            int partHeight = box[3] - box[1] + 1;
            BufferedImage part = new BufferedImage(partWidth, partHeight, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < partHeight; y++) {
                for (int x = 0; x < partWidth; x++) {
                    int source = (box[1] + y) * width + box[0] + x;
                    if (label[source] == mark) {
                        part.setRGB(x, y, cut.getRGB(box[0] + x, box[1] + y));
                    }
                }
            }
            parts.add(new Part(part, box[0], box[1]));
        }
        return parts;
    }

    /**
     * Доедает мягкую тень у границы уже снятого фона: несколько шагов с большим допуском.
     * <p>
     * Строгий допуск оставляет вокруг фигур плёнку из полутонов, и через неё персонаж склеивается
     * с соседним рисунком в один кусок. Просто поднять допуск нельзя — светлое платье отличается
     * от серого листа не сильнее этой плёнки и исчезнет целиком. Спасает глубина: тень узкая и
     * снимается за несколько шагов, а от большого поля одежды отъедается только кромка, которую
     * всё равно сглаживает прозрачность края.
     */
    private static void creep(BufferedImage image, boolean[] outside, int wide) {
        int width = image.getWidth();
        int height = image.getHeight();
        Deque<int[]> front = new ArrayDeque<>();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (outside[y * width + x]) {
                    front.add(new int[]{x, y});
                }
            }
        }
        for (int step = 0; step < CREEP && !front.isEmpty(); step++) {
            Deque<int[]> next = new ArrayDeque<>();
            for (int[] point : front) {
                // с чем сравнивать, знает сам фон: сосед, который мы уже сняли, и есть здешний
                // цвет листа — при слоистом фоне и градиенте единого цвета попросту нет
                int here = image.getRGB(point[0], point[1]);
                for (int[] move : STEPS) {
                    int nx = point[0] + move[0];
                    int ny = point[1] + move[1];
                    if (nx < 0 || ny < 0 || nx >= width || ny >= height) {
                        continue;
                    }
                    int at = ny * width + nx;
                    if (!outside[at] && close(image.getRGB(nx, ny), here, wide)) {
                        outside[at] = true;
                        next.add(new int[]{nx, ny});
                    }
                }
            }
            front = next;
        }
    }

    /**
     * Отделяет ли пятно от снятого фона тонкая стенка. Считаем по-простому: расходимся от пятна
     * во все стороны на несколько шагов и смотрим, не вышли ли наружу.
     */
    private static boolean thinWall(boolean[] outside, int width, int height, List<Integer> pocket) {
        int reach = Math.max(6, Math.min(20, Math.min(width, height) / 80));
        boolean[] seen = new boolean[width * height];
        Deque<int[]> front = new ArrayDeque<>();
        for (int at : pocket) {
            seen[at] = true;
            front.add(new int[]{at % width, at / width});
        }
        for (int step = 0; step < reach && !front.isEmpty(); step++) {
            Deque<int[]> next = new ArrayDeque<>();
            for (int[] point : front) {
                for (int[] move : STEPS) {
                    int nx = point[0] + move[0];
                    int ny = point[1] + move[1];
                    if (nx < 0 || ny < 0 || nx >= width || ny >= height) {
                        return true;                     // пятно у самого края листа — это фон
                    }
                    int at = ny * width + nx;
                    if (seen[at]) {
                        continue;
                    }
                    if (outside[at]) {
                        return true;
                    }
                    seen[at] = true;
                    next.add(new int[]{nx, ny});
                }
            }
            front = next;
        }
        return false;
    }

    /** Ужимает рисунок внутрь: перемычка тоньше двух радиусов при этом рвётся. */
    private static boolean[] shrink(boolean[] solid, int width, int height, int reach) {
        boolean[] core = solid.clone();
        for (int step = 0; step < reach; step++) {
            boolean[] next = new boolean[core.length];
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int at = y * width + x;
                    next[at] = core[at]
                            && (x > 0 && core[at - 1]) && (x + 1 < width && core[at + 1])
                            && (y > 0 && core[at - width]) && (y + 1 < height && core[at + width]);
                }
            }
            core = next;
        }
        return core;
    }

    /** Нумерует ядра: каждое связное пятно ужатой картинки — своя будущая фигура. */
    private static void markCores(boolean[] core, int[] label, List<int[]> boxes,
                                  int width, int height) {
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int at = y * width + x;
                if (!core[at] || label[at] != 0) {
                    continue;
                }
                int mark = boxes.size() + 1;
                int[] box = {x, y, x, y, 0};
                Deque<int[]> queue = new ArrayDeque<>();
                queue.add(new int[]{x, y});
                label[at] = mark;
                while (!queue.isEmpty()) {
                    int[] point = queue.poll();
                    stretch(box, point[0], point[1]);
                    for (int[] step : STEPS) {
                        int nx = point[0] + step[0];
                        int ny = point[1] + step[1];
                        if (nx < 0 || ny < 0 || nx >= width || ny >= height) {
                            continue;
                        }
                        int next = ny * width + nx;
                        if (core[next] && label[next] == 0) {
                            label[next] = mark;
                            queue.add(new int[]{nx, ny});
                        }
                    }
                }
                boxes.add(box);
            }
        }
    }

    /** Возвращает ядрам съеденное: волна идёт от всех ядер сразу, поэтому делит поровну. */
    private static void grow(int[] label, boolean[] solid, List<int[]> boxes,
                             int width, int height) {
        Deque<int[]> queue = new ArrayDeque<>();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (label[y * width + x] != 0) {
                    queue.add(new int[]{x, y});
                }
            }
        }
        while (!queue.isEmpty()) {
            int[] point = queue.poll();
            int mark = label[point[1] * width + point[0]];
            boxes.get(mark - 1)[4]++;
            stretch(boxes.get(mark - 1), point[0], point[1]);
            for (int[] step : STEPS) {
                int nx = point[0] + step[0];
                int ny = point[1] + step[1];
                if (nx < 0 || ny < 0 || nx >= width || ny >= height) {
                    continue;
                }
                int next = ny * width + nx;
                if (solid[next] && label[next] == 0) {
                    label[next] = mark;
                    queue.add(new int[]{nx, ny});
                }
            }
        }
    }

    private static void stretch(int[] box, int x, int y) {
        box[0] = Math.min(box[0], x);
        box[1] = Math.min(box[1], y);
        box[2] = Math.max(box[2], x);
        box[3] = Math.max(box[3], y);
    }

    private static void seed(BufferedImage image, boolean[] outside, Deque<int[]> queue,
                             int x, int y, int[] field, int tolerance) {
        if (x < 0 || y < 0 || x >= image.getWidth() || y >= image.getHeight()) {
            return;
        }
        int at = y * image.getWidth() + x;
        if (outside[at]) {
            return;
        }
        // сравниваем только с ожидаемым цветом фона: заливка «по соседу», разрешающая уходить
        // дальше, на светлых местах рисунка просачивается сквозь контур и режет фигуру на части
        if (!close(image.getRGB(x, y), field[at], tolerance)) {
            return;
        }
        outside[at] = true;
        queue.add(new int[]{x, y});
    }

    private static boolean touchesBackground(boolean[] outside, int width, int height, int x, int y) {
        return (x > 0 && outside[y * width + x - 1])
                || (x + 1 < width && outside[y * width + x + 1])
                || (y > 0 && outside[(y - 1) * width + x])
                || (y + 1 < height && outside[(y + 1) * width + x]);
    }

    /** Чем ближе краевой пиксель к фону, тем он прозрачнее: так пропадает кайма от сглаживания. */
    private static int edgeAlpha(int rgb, int background, int tolerance) {
        int far = tolerance * SOFT;
        int distance = distance(rgb, background);
        if (distance >= far) {
            return 255;
        }
        return Math.max(MIN_ALPHA, Math.min(255, 255 * (distance - tolerance) / (far - tolerance)));
    }

    private static boolean close(int left, int right, int tolerance) {
        return distance(left, right) <= tolerance;
    }

    /** Насколько цвета расходятся: берём самый непохожий канал. */
    private static int distance(int left, int right) {
        return Math.max(Math.abs(((left >> 16) & 0xFF) - ((right >> 16) & 0xFF)),
                Math.max(Math.abs(((left >> 8) & 0xFF) - ((right >> 8) & 0xFF)),
                        Math.abs((left & 0xFF) - (right & 0xFF))));
    }
}
