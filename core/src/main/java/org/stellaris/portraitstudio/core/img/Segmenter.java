package org.stellaris.portraitstudio.core.img;

import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.FloatBuffer;
import java.nio.file.Path;
import java.util.Map;

/**
 * Отделяет персонажа от фона нейросетью — там, где цвет уже не помогает.
 * <p>
 * Заливка от краёв умеет ровно одно: отличать цвет листа от цвета краски. Персонаж в вихре
 * спецэффектов, на нарисованном заднике или в рамке с узором ей не по силам — там нужно понимать,
 * где вообще персонаж. Этим и занимается модель: она возвращает карту того, насколько каждый
 * пиксель принадлежит фигуре, а мы превращаем её в прозрачность.
 * <p>
 * Рантайм не вкомпилирован, а подгружается из скачанного файла, поэтому обращаемся к нему через
 * рефлексию. Наружу это не протекает: данные ходят обычными массивами {@code float}.
 */
public class Segmenter implements AutoCloseable {
    /** Сторона квадрата, на который модель смотрит; лист приводится к нему и обратно. */
    private static final int SIDE = 1024;

    private final Object environment;
    private final Object session;
    private final Class<?> tensorClass;
    private final Class<?> environmentClass;
    private final String inputName;
    private final URLClassLoader loader;

    /**
     * Поднимает модель. Дорого — секунды и сотни мегабайт памяти, — поэтому держат её открытой,
     * пока разбирают папку, и закрывают одним разом.
     */
    public Segmenter(Path runtimeJar, Path model) throws IOException {
        try {
            loader = new URLClassLoader(new URL[]{runtimeJar.toUri().toURL()},
                    Segmenter.class.getClassLoader());
            environmentClass = loader.loadClass("ai.onnxruntime.OrtEnvironment");
            tensorClass = loader.loadClass("ai.onnxruntime.OnnxTensor");
            Class<?> optionsClass = loader.loadClass("ai.onnxruntime.OrtSession$SessionOptions");
            environment = environmentClass.getMethod("getEnvironment").invoke(null);
            Object options = optionsClass.getConstructor().newInstance();
            session = environmentClass.getMethod("createSession", String.class, optionsClass)
                    .invoke(environment, model.toString(), options);
            Object names = session.getClass().getMethod("getInputNames").invoke(session);
            inputName = (String) ((Iterable<?>) names).iterator().next();
        } catch (ReflectiveOperationException | RuntimeException broken) {
            throw new IOException("не удалось поднять нейросеть: " + broken, broken);
        }
    }

    /**
     * @return копия картинки, где фон стал прозрачным
     * @param cut насколько уверенной должна быть модель, чтобы пиксель остался: 0..255
     */
    public BufferedImage cut(BufferedImage image, int cut) throws IOException {
        int[] mask = mask(image);
        int width = image.getWidth();
        int height = image.getHeight();
        BufferedImage clear = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int weight = mask[y * width + x];
                if (weight < cut) {
                    continue;
                }
                // растягиваем остаток на всю шкалу: у края фигуры уверенность падает плавно,
                // и без этого по контуру остаётся полупрозрачная бахрома
                int alpha = Math.min(255, (weight - cut) * 255 / Math.max(1, 255 - cut));
                clear.setRGB(x, y, (alpha << 24) | (image.getRGB(x, y) & 0xFFFFFF));
            }
        }
        return clear;
    }

    /**
     * Проходит нейросетью по уже правленой картинке, а не по исходному листу.
     * <p>
     * Смысл в накоплении: сначала лист разбирают заливкой, потом убирают лишнее руками, и только
     * после этого зовут модель — ей достаётся картинка, где мешавшего уже нет, и решение выходит
     * точнее. Каждый следующий вызов работает поверх предыдущего: новая прозрачность не заменяет
     * старую, а добавляется к ней, поэтому однажды убранное обратно не появится.
     */
    public BufferedImage refine(BufferedImage image, int cut) throws IOException {
        int width = image.getWidth();
        int height = image.getHeight();
        // прозрачное подкладываем белым: модель ждёт картинку, а не дыры, и чёрные дыры она
        // приняла бы за фигуру
        BufferedImage onPaper = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D graphics = onPaper.createGraphics();
        graphics.setColor(java.awt.Color.WHITE);
        graphics.fillRect(0, 0, width, height);
        graphics.drawImage(image, 0, 0, null);
        graphics.dispose();

        int[] mask = mask(onPaper);
        BufferedImage clear = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int at = y * width + x;
                int was = image.getRGB(x, y) >>> 24;
                if (was == 0 || mask[at] < cut) {
                    continue;
                }
                int fresh = Math.min(255, (mask[at] - cut) * 255 / Math.max(1, 255 - cut));
                clear.setRGB(x, y, (Math.min(was, fresh) << 24) | (image.getRGB(x, y) & 0xFFFFFF));
            }
        }
        return clear;
    }

    /** Карта принадлежности к фигуре, 0..255 на пиксель исходной картинки. */
    public int[] mask(BufferedImage image) throws IOException {
        float[] input = prepare(image);
        float[][][][] output;
        try {
            Object tensor = tensorClass
                    .getMethod("createTensor", environmentClass, FloatBuffer.class, long[].class)
                    .invoke(null, environment, FloatBuffer.wrap(input),
                            new long[]{1, 3, SIDE, SIDE});
            try {
                Object result = session.getClass().getMethod("run", Map.class)
                        .invoke(session, Map.of(inputName, tensor));
                try {
                    Object first = result.getClass().getMethod("get", int.class).invoke(result, 0);
                    output = (float[][][][]) first.getClass().getMethod("getValue").invoke(first);
                } finally {
                    ((AutoCloseable) result).close();
                }
            } finally {
                ((AutoCloseable) tensor).close();
            }
        } catch (ReflectiveOperationException | RuntimeException broken) {
            throw new IOException("нейросеть не справилась с картинкой: " + broken, broken);
        } catch (Exception closing) {
            throw new IOException(closing);
        }
        return spread(output[0][0], image.getWidth(), image.getHeight());
    }

    /** Лист сжимается до квадрата модели и раскладывается по каналам, как она ожидает. */
    private static float[] prepare(BufferedImage image) {
        BufferedImage square = new BufferedImage(SIDE, SIDE, BufferedImage.TYPE_INT_RGB);
        square.createGraphics().drawImage(
                image.getScaledInstance(SIDE, SIDE, Image.SCALE_SMOOTH), 0, 0, null);
        int[] pixels = square.getRGB(0, 0, SIDE, SIDE, null, 0, SIDE);
        int brightest = 1;
        for (int rgb : pixels) {
            brightest = Math.max(brightest, Math.max((rgb >> 16) & 0xFF,
                    Math.max((rgb >> 8) & 0xFF, rgb & 0xFF)));
        }
        float[] input = new float[3 * SIDE * SIDE];
        int plane = SIDE * SIDE;
        for (int at = 0; at < plane; at++) {
            int rgb = pixels[at];
            input[at] = (float) (((rgb >> 16) & 0xFF) / (double) brightest - 0.5);
            input[plane + at] = (float) (((rgb >> 8) & 0xFF) / (double) brightest - 0.5);
            input[2 * plane + at] = (float) ((rgb & 0xFF) / (double) brightest - 0.5);
        }
        return input;
    }

    /** Квадратная карта модели растягивается обратно под размер картинки. */
    private static int[] spread(float[][] pred, int width, int height) {
        float low = Float.MAX_VALUE;
        float high = -Float.MAX_VALUE;
        for (float[] row : pred) {
            for (float value : row) {
                low = Math.min(low, value);
                high = Math.max(high, value);
            }
        }
        float span = Math.max(1e-6f, high - low);

        int[] mask = new int[width * height];
        for (int y = 0; y < height; y++) {
            int row = Math.min(SIDE - 1, y * SIDE / height);
            for (int x = 0; x < width; x++) {
                int column = Math.min(SIDE - 1, x * SIDE / width);
                mask[y * width + x] = (int) ((pred[row][column] - low) / span * 255);
            }
        }
        return mask;
    }

    @Override
    public void close() throws IOException {
        try {
            ((AutoCloseable) session).close();
            loader.close();
        } catch (Exception ignored) {
            // закрываем на выходе, и жаловаться тут уже некому
        }
    }
}
