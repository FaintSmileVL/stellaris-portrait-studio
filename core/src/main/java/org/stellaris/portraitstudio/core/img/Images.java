package org.stellaris.portraitstudio.core.img;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;

/**
 * Работа с картинками портретов. Только PNG: DDS игра для 2D-портретов не требует, а надёжного
 * читателя DXT в JDK нет.
 */
public class Images {
    /** Высота портрета в пикселях, к которой приводятся картинки. */
    public static final int PORTRAIT_HEIGHT = 380;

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
