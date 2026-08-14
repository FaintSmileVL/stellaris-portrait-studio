package org.stellaris.portraitstudio.core.img;

import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Правка вырезанной фигуры по одному щелчку.
 * <p>
 * Автоматика доходит до предела там, где цвет фигуры совпадает с цветом листа, а рядом с
 * персонажем нарисованы трава, рамка или подпись — отличить их от него самого нельзя, это решает
 * человек. Здесь ровно три действия, которых для такой доводки хватает: убрать пятно, оставить
 * только выбранную фигуру и вернуть стёртое обратно с листа.
 */
public final class Retouch {
    /** Насколько цвет может отличаться от того, по которому щёлкнули, и попасть в ту же область. */
    public static final int TOLERANCE = 40;

    private static final int[][] STEPS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private Retouch() {
    }

    /** Убирает область одного цвета вокруг точки: остаток фона, надпись, лишний предмет. */
    public static BufferedImage erase(BufferedImage image, int x, int y, int tolerance) {
        BufferedImage copy = copy(image);
        if (!inside(copy, x, y)) {
            return copy;
        }
        int start = copy.getRGB(x, y);
        walk(copy, x, y, (rgb, at) -> alike(rgb, start, tolerance), (target, at) ->
                target.setRGB(at[0], at[1], 0));
        return copy;
    }

    /**
     * Оставляет только ту фигуру, по которой щёлкнули: всё, что с ней не соединено, пропадает.
     * Одним движением убирает и траву у ног, и подпись художника, и рамку листа.
     */
    public static BufferedImage keep(BufferedImage image, int x, int y) {
        int width = image.getWidth();
        int height = image.getHeight();
        BufferedImage copy = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        if (!inside(image, x, y) || (image.getRGB(x, y) >>> 24) == 0) {
            return copy(image);                          // щёлкнули по пустому месту — не трогаем
        }
        boolean[] kept = new boolean[width * height];
        Deque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[]{x, y});
        kept[y * width + x] = true;
        while (!queue.isEmpty()) {
            int[] point = queue.poll();
            copy.setRGB(point[0], point[1], image.getRGB(point[0], point[1]));
            for (int[] step : STEPS) {
                int nx = point[0] + step[0];
                int ny = point[1] + step[1];
                if (nx < 0 || ny < 0 || nx >= width || ny >= height) {
                    continue;
                }
                int at = ny * width + nx;
                if (!kept[at] && (image.getRGB(nx, ny) >>> 24) != 0) {
                    kept[at] = true;
                    queue.add(new int[]{nx, ny});
                }
            }
        }
        return copy;
    }

    /**
     * Возвращает стёртое: область берётся с исходного листа, по которому фигуру и вырезали.
     *
     * @param sheet   лист целиком
     * @param offsetX смещение фигуры внутри листа
     */
    public static BufferedImage restore(BufferedImage image, BufferedImage sheet,
                                        int offsetX, int offsetY, int x, int y, int tolerance) {
        BufferedImage copy = copy(image);
        int sheetX = x + offsetX;
        int sheetY = y + offsetY;
        if (!inside(copy, x, y) || !inside(sheet, sheetX, sheetY)) {
            return copy;
        }
        int start = sheet.getRGB(sheetX, sheetY);
        int width = copy.getWidth();
        int height = copy.getHeight();
        boolean[] seen = new boolean[width * height];
        Deque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[]{x, y});
        seen[y * width + x] = true;
        while (!queue.isEmpty()) {
            int[] point = queue.poll();
            copy.setRGB(point[0], point[1],
                    0xFF000000 | sheet.getRGB(point[0] + offsetX, point[1] + offsetY));
            for (int[] step : STEPS) {
                int nx = point[0] + step[0];
                int ny = point[1] + step[1];
                if (nx < 0 || ny < 0 || nx >= width || ny >= height) {
                    continue;
                }
                int at = ny * width + nx;
                if (seen[at] || (copy.getRGB(nx, ny) >>> 24) == 255) {
                    continue;                            // сюда возвращать нечего, тут и так рисунок
                }
                if (alike(sheet.getRGB(nx + offsetX, ny + offsetY), start, tolerance)) {
                    seen[at] = true;
                    queue.add(new int[]{nx, ny});
                }
            }
        }
        return copy;
    }

    /**
     * Оставляет только то, что попало в рамку. Когда трава у ног, подпись и рамка листа срослись
     * с фигурой в одно целое, разбирать их по пятнышку бессмысленно — проще обвести персонажа.
     */
    public static BufferedImage crop(BufferedImage image, int x, int y, int width, int height) {
        BufferedImage copy = copy(image);
        for (int at = 0; at < copy.getHeight(); at++) {
            for (int across = 0; across < copy.getWidth(); across++) {
                if (across < x || at < y || across >= x + width || at >= y + height) {
                    copy.setRGB(across, at, 0);
                }
            }
        }
        return copy;
    }

    /** Стирает всё внутри рамки: подпись поперёк платья убирается именно так. */
    public static BufferedImage wipe(BufferedImage image, int x, int y, int width, int height) {
        BufferedImage copy = copy(image);
        for (int at = Math.max(0, y); at < Math.min(copy.getHeight(), y + height); at++) {
            for (int across = Math.max(0, x); across < Math.min(copy.getWidth(), x + width); across++) {
                copy.setRGB(across, at, 0);
            }
        }
        return copy;
    }

    /**
     * Оставляет только обведённое от руки. Рамка не помогает, когда двое персонажей стоят
     * внахлёст: прямоугольник вокруг одного захватывает половину другого, а обводка — нет.
     *
     * @param points точки обводки подряд: x, y, x, y…
     * @param keep   true — оставить внутри обводки, false — наоборот, стереть внутри
     */
    public static BufferedImage lasso(BufferedImage image, int[] points, boolean keep) {
        if (points.length < 6) {
            return copy(image);                          // меньше трёх точек — это не обводка
        }
        java.awt.geom.Path2D.Float path = new java.awt.geom.Path2D.Float();
        path.moveTo(points[0], points[1]);
        for (int at = 2; at + 1 < points.length; at += 2) {
            path.lineTo(points[at], points[at + 1]);
        }
        path.closePath();

        BufferedImage copy = copy(image);
        for (int y = 0; y < copy.getHeight(); y++) {
            for (int x = 0; x < copy.getWidth(); x++) {
                if (path.contains(x + 0.5, y + 0.5) != keep) {
                    copy.setRGB(x, y, 0);
                }
            }
        }
        return copy;
    }

    /** Обрезает прозрачные поля: после правки фигура обычно занимает меньше места. */
    public static BufferedImage trim(BufferedImage image) {
        int[] box = bounds(image);
        return box == null ? image : image.getSubimage(box[0], box[1], box[2], box[3]);
    }

    /**
     * Где на картинке рисунок.
     *
     * @return {x, y, ширина, высота} или null, если не осталось ни одного непрозрачного пикселя
     */
    public static int[] bounds(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        int left = width, top = height, right = -1, bottom = -1;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if ((image.getRGB(x, y) >>> 24) != 0) {
                    left = Math.min(left, x);
                    top = Math.min(top, y);
                    right = Math.max(right, x);
                    bottom = Math.max(bottom, y);
                }
            }
        }
        return right < 0 ? null : new int[]{left, top, right - left + 1, bottom - top + 1};
    }

    private interface Match {
        boolean fits(int rgb, int at);
    }

    private interface Paint {
        void apply(BufferedImage image, int[] at);
    }

    /** Разливка от точки по подходящим соседям — общая часть для «стереть» и её родни. */
    private static void walk(BufferedImage image, int x, int y, Match match, Paint paint) {
        int width = image.getWidth();
        int height = image.getHeight();
        boolean[] seen = new boolean[width * height];
        Deque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[]{x, y});
        seen[y * width + x] = true;
        while (!queue.isEmpty()) {
            int[] point = queue.poll();
            paint.apply(image, point);
            for (int[] step : STEPS) {
                int nx = point[0] + step[0];
                int ny = point[1] + step[1];
                if (nx < 0 || ny < 0 || nx >= width || ny >= height) {
                    continue;
                }
                int at = ny * width + nx;
                if (!seen[at] && match.fits(image.getRGB(nx, ny), at)) {
                    seen[at] = true;
                    queue.add(new int[]{nx, ny});
                }
            }
        }
    }

    /** Прозрачное считаем похожим на прозрачное, иначе стирание останавливается на своих же следах. */
    private static boolean alike(int left, int right, int tolerance) {
        boolean leftClear = (left >>> 24) == 0;
        boolean rightClear = (right >>> 24) == 0;
        if (leftClear || rightClear) {
            return leftClear && rightClear;
        }
        return Math.abs(((left >> 16) & 0xFF) - ((right >> 16) & 0xFF)) <= tolerance
                && Math.abs(((left >> 8) & 0xFF) - ((right >> 8) & 0xFF)) <= tolerance
                && Math.abs((left & 0xFF) - (right & 0xFF)) <= tolerance;
    }

    private static boolean inside(BufferedImage image, int x, int y) {
        return x >= 0 && y >= 0 && x < image.getWidth() && y < image.getHeight();
    }

    private static BufferedImage copy(BufferedImage image) {
        BufferedImage copy = new BufferedImage(image.getWidth(), image.getHeight(),
                BufferedImage.TYPE_INT_ARGB);
        copy.createGraphics().drawImage(image, 0, 0, null);
        return copy;
    }
}
