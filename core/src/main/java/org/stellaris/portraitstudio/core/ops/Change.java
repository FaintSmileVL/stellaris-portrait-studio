package org.stellaris.portraitstudio.core.ops;

import java.nio.file.Path;

/** Одно изменение в моде: файл правил, картинка или удаление. */
public class Change {
    public enum Kind {WRITE_TEXT, WRITE_IMAGE, DELETE}

    private final Kind kind;
    private final Path target;
    private final String text;
    private final Path imageSource;
    private final int imageHeight;
    private final java.awt.image.BufferedImage picture;

    private Change(Kind kind, Path target, String text, Path imageSource, int imageHeight,
                   java.awt.image.BufferedImage picture) {
        this.kind = kind;
        this.target = target;
        this.text = text;
        this.imageSource = imageSource;
        this.imageHeight = imageHeight;
        this.picture = picture;
    }

    public static Change text(Path target, String text) {
        return new Change(Kind.WRITE_TEXT, target, text, null, 0, null);
    }

    /** Картинка копируется с приведением к нужной высоте; 0 — оставить как есть. */
    public static Change image(Path target, Path source, int height) {
        return new Change(Kind.WRITE_IMAGE, target, null, source, height, null);
    }

    /** Картинка, собранная в памяти: вырезанная фигура, у которой нет своего файла-исходника. */
    public static Change picture(Path target, java.awt.image.BufferedImage picture) {
        return new Change(Kind.WRITE_IMAGE, target, null, null, 0, picture);
    }

    public static Change delete(Path target) {
        return new Change(Kind.DELETE, target, null, null, 0, null);
    }

    public java.awt.image.BufferedImage picture() {
        return picture;
    }

    public Kind kind() {
        return kind;
    }

    public Path target() {
        return target;
    }

    public String text() {
        return text;
    }

    public Path imageSource() {
        return imageSource;
    }

    public int imageHeight() {
        return imageHeight;
    }
}
