package org.stellaris.portraitstudio.core.img;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Работа с картинками портретов. Только PNG: DDS игра для 2D-портретов не требует, а надёжного
 * читателя DXT в JDK нет.
 * <p>
 * Замер 16.08.2026 по 86 модам мастерской: {@code texturefile} объявляют три, живых ссылок на
 * {@code .dds} — ноль (единственная закомментирована, это копия такой же закомментированной
 * строки из ванилы). Портреты мододелы кладут в PNG; DDS у них — развёртки для 3D-моделей,
 * которые показывать как портреты и не нужно.
 */
public class Images {
    /** Высота портрета в пикселях, к которой приводятся картинки. */
    public static final int PORTRAIT_HEIGHT = 380;

    /** Что ImageIO читает без сторонних плагинов — из этого и собирается набор портретов. */
    public static final List<String> SUPPORTED_INPUT = List.of(".png", ".jpg", ".jpeg", ".bmp", ".gif");

    public static boolean isImage(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        return SUPPORTED_INPUT.stream().anyMatch(name::endsWith);
    }

    /** Картинки из папки по алфавиту: порядок задаёт нумерацию портретов в наборе. */
    public static List<Path> listImages(Path dir) throws IOException {
        List<Path> images = new ArrayList<>();
        if (!Files.isDirectory(dir)) {
            return images;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path path : stream) {
                if (Files.isRegularFile(path) && isImage(path)) {
                    images.add(path);
                }
            }
        }
        images.sort(Comparator.comparing(path -> path.getFileName().toString()));
        return images;
    }

    /** Размеры картинки из заголовка: раскодировать её целиком ради двух чисел незачем. */
    public static int[] sizeOf(Path file) throws IOException {
        try (javax.imageio.stream.ImageInputStream stream =
                     ImageIO.createImageInputStream(file.toFile())) {
            java.util.Iterator<javax.imageio.ImageReader> readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                throw new IOException("Формат не распознан: " + file);
            }
            javax.imageio.ImageReader reader = readers.next();
            try {
                reader.setInput(stream);
                return new int[]{reader.getWidth(0), reader.getHeight(0)};
            } finally {
                reader.dispose();
            }
        }
    }

    /** Какой станет ширина, когда картинку приведут к нужной высоте. */
    public static int widthAtHeight(int width, int height, int wantedHeight) {
        return height <= 0 ? width : (int) Math.round(width * (double) wantedHeight / height);
    }

    public static BufferedImage read(Path file) throws IOException {
        BufferedImage image = ImageIO.read(file.toFile());
        if (image == null) {
            throw new IOException("Формат не распознан: " + file);
        }
        return image;
    }

    /** Масштабирует по высоте, сохраняя пропорции и альфу. */
    public static BufferedImage scaleToHeight(BufferedImage source, int height) {
        double scale = (double) height / source.getHeight();
        int width = (int) Math.round(source.getWidth() * scale);
        BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = scaled.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        graphics.drawImage(source, 0, 0, width, height, null);
        graphics.dispose();
        return scaled;
    }

    /** Миниатюра для сетки превью: ограничение по большей стороне. */
    public static BufferedImage thumbnail(BufferedImage source, int maxSide) {
        double scale = (double) maxSide / Math.max(source.getWidth(), source.getHeight());
        if (scale >= 1) {
            return source;
        }
        int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
        BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = scaled.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(source, 0, 0, width, height, null);
        graphics.dispose();
        return scaled;
    }

    public static void writePng(BufferedImage image, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        ImageIO.write(image, "png", target.toFile());
    }

    /** MD5 файла — чтобы отличать разные картинки от копий одной и той же под другим именем. */
    public static String contentHash(Path file) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            StringBuilder hex = new StringBuilder();
            for (byte b : digest.digest(Files.readAllBytes(file))) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            return null;                                 // файла нет или недоступен
        }
    }
}
