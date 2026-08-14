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
    /** Соседи пикселя: по диагонали не ходим, иначе фигуры цепляются углами. */
    private static final int[][] STEPS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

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
     * Подбирает допуск по самому листу. Общий допуск в 30 единиц — это много: белое платье или
     * светлые волосы отличаются от серого листа всего на два десятка, и заливка съедает их вместе
     * с фоном. Фон при этом почти не шумит, так что мерка берётся с него самого — по рамке в
     * несколько пикселей, а от фигур, заходящих на край, спасает четверть отброшенных значений.
     *
     * @return допуск от {@value MIN_TOLERANCE} до {@value TOLERANCE}
     */
    public static int toleranceOf(BufferedImage image, int background) {
        int width = image.getWidth();
        int height = image.getHeight();
        int band = Math.max(1, Math.min(3, Math.min(width, height) / 2));
        List<Integer> diffs = new ArrayList<>();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (x < band || y < band || x >= width - band || y >= height - band) {
                    diffs.add(distance(image.getRGB(x, y), background));
                }
            }
        }
        diffs.sort(Comparator.naturalOrder());
        int noise = diffs.get(diffs.size() * 3 / 4);
        return Math.max(MIN_TOLERANCE, Math.min(TOLERANCE, noise * 2 + 6));
    }

    /**
     * @return копия с прозрачным фоном; исходник не меняется
     * <p>
     * Край фигуры нарисован со сглаживанием: пиксели контура наполовину состоят из цвета листа.
     * Они получают частичную прозрачность — тем большую, чем ближе к фону, иначе вокруг портрета
     * в игре видна светлая кайма.
     */
    public static BufferedImage removeBackground(BufferedImage image, int background, int tolerance) {
        int width = image.getWidth();
        int height = image.getHeight();
        boolean[] outside = new boolean[width * height];
        Deque<int[]> queue = new ArrayDeque<>();
        for (int x = 0; x < width; x++) {
            seed(image, outside, queue, x, 0, background, tolerance);
            seed(image, outside, queue, x, height - 1, background, tolerance);
        }
        for (int y = 0; y < height; y++) {
            seed(image, outside, queue, 0, y, background, tolerance);
            seed(image, outside, queue, width - 1, y, background, tolerance);
        }
        while (!queue.isEmpty()) {
            int[] point = queue.poll();
            for (int[] step : STEPS) {
                seed(image, outside, queue, point[0] + step[0], point[1] + step[1],
                        background, tolerance);
            }
        }

        creep(image, outside, background, Math.min(TOLERANCE, tolerance * SOFT));

        BufferedImage cut = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (outside[y * width + x]) {
                    continue;                            // новая картинка и так пуста
                }
                int rgb = image.getRGB(x, y);
                int alpha = touchesBackground(outside, width, height, x, y)
                        ? edgeAlpha(rgb, background, tolerance) : 255;
                cut.setRGB(x, y, (alpha << 24) | (rgb & 0xFFFFFF));
            }
        }
        return cut;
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
    public static List<BufferedImage> parts(BufferedImage cut, double minPart) {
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

        List<BufferedImage> parts = new ArrayList<>();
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
            parts.add(part);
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
    private static void creep(BufferedImage image, boolean[] outside, int background, int wide) {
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
                for (int[] move : STEPS) {
                    int nx = point[0] + move[0];
                    int ny = point[1] + move[1];
                    if (nx < 0 || ny < 0 || nx >= width || ny >= height) {
                        continue;
                    }
                    int at = ny * width + nx;
                    if (!outside[at] && close(image.getRGB(nx, ny), background, wide)) {
                        outside[at] = true;
                        next.add(new int[]{nx, ny});
                    }
                }
            }
            front = next;
        }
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
                             int x, int y, int background, int tolerance) {
        if (x < 0 || y < 0 || x >= image.getWidth() || y >= image.getHeight()) {
            return;
        }
        int at = y * image.getWidth() + x;
        if (outside[at]) {
            return;
        }
        // сравниваем только с цветом фона: заливка «по соседу», разрешающая уходить дальше, на
        // светлых местах рисунка просачивается сквозь контур и разрезает фигуру на части
        if (!close(image.getRGB(x, y), background, tolerance)) {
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
