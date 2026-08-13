package org.stellaris.portraitstudio.core.ops;

import org.stellaris.portraitstudio.core.img.Images;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Применяет подготовленные изменения. Перед перезаписью или удалением файл уходит в бэкап внутри
 * мода: утилита работает с чужими папками, и откат должен быть возможен без нашей помощи.
 */
public class Applier {
    public static final String BACKUP_DIR = ".sps-backup";

    /** Что получилось: сколько файлов затронуто и куда сложены прежние версии. */
    public static class Result {
        public final int written;
        public final int deleted;
        public final Path backup;

        Result(int written, int deleted, Path backup) {
            this.written = written;
            this.deleted = deleted;
            this.backup = backup;
        }
    }

    private final Path modDir;

    public Applier(Path modDir) {
        this.modDir = modDir;
    }

    public Result apply(ChangeSet changeSet) throws IOException {
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path backup = modDir.resolve(BACKUP_DIR).resolve(stamp);
        int written = 0;
        int deleted = 0;

        for (Change change : changeSet.changes()) {
            Path target = change.target();
            backupIfExists(target, backup);
            switch (change.kind()) {
                case WRITE_TEXT:
                    Files.createDirectories(target.getParent());
                    Files.write(target, change.text().getBytes(StandardCharsets.UTF_8));
                    written++;
                    break;
                case WRITE_IMAGE:
                    writeImage(change, target);
                    written++;
                    break;
                case DELETE:
                    if (Files.deleteIfExists(target)) {
                        deleted++;
                    }
                    break;
            }
        }
        return new Result(written, deleted, Files.exists(backup) ? backup : null);
    }

    private void writeImage(Change change, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        if (change.imageHeight() <= 0) {
            Files.copy(change.imageSource(), target, StandardCopyOption.REPLACE_EXISTING);
            return;
        }
        BufferedImage source = Images.read(change.imageSource());
        Images.writePng(Images.scaleToHeight(source, change.imageHeight()), target);
    }

    /** Копия прежней версии с сохранением структуры путей относительно мода. */
    private void backupIfExists(Path target, Path backup) throws IOException {
        if (!Files.exists(target)) {
            return;
        }
        Path relative = modDir.relativize(target);
        Path copy = backup.resolve(relative);
        Files.createDirectories(copy.getParent());
        Files.copy(target, copy, StandardCopyOption.REPLACE_EXISTING);
    }
}
