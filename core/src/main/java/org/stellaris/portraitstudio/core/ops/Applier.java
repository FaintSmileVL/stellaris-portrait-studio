package org.stellaris.portraitstudio.core.ops;

import org.stellaris.portraitstudio.core.img.Images;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Применяет подготовленные изменения. Перед перезаписью или удалением файл уходит в бэкап внутри
 * мода: утилита работает с чужими папками, и откат должен быть возможен без нашей помощи.
 */
public class Applier {
    public static final String BACKUP_DIR = ".sps-backup";
    /** Список того, что сделала одна правка: без него откат не знал бы, что мы создали с нуля. */
    public static final String MANIFEST = "changes.txt";

    private static final String NEW = "NEW";
    private static final String OVERWRITTEN = "OVERWRITTEN";
    private static final String DELETED = "DELETED";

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

    /** Точка отката: одна применённая правка со своим списком файлов. */
    public static class Point {
        public final Path dir;
        public final String stamp;
        public final String title;
        public final int files;

        Point(Path dir, String stamp, String title, int files) {
            this.dir = dir;
            this.stamp = stamp;
            this.title = title;
            this.files = files;
        }
    }

    private final Path modDir;

    public Applier(Path modDir) {
        this.modDir = modDir;
    }

    public Result apply(ChangeSet changeSet) throws IOException {
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path backup = modDir.resolve(BACKUP_DIR).resolve(stamp);
        List<String> manifest = new ArrayList<>();
        int written = 0;
        int deleted = 0;

        for (Change change : changeSet.changes()) {
            Path target = change.target();
            boolean existed = Files.exists(target);
            backupIfExists(target, backup);
            switch (change.kind()) {
                case WRITE_TEXT:
                    Files.createDirectories(target.getParent());
                    Files.write(target, change.text().getBytes(StandardCharsets.UTF_8));
                    manifest.add((existed ? OVERWRITTEN : NEW) + " " + relative(target));
                    written++;
                    break;
                case WRITE_IMAGE:
                    writeImage(change, target);
                    manifest.add((existed ? OVERWRITTEN : NEW) + " " + relative(target));
                    written++;
                    break;
                case DELETE:
                    if (Files.deleteIfExists(target)) {
                        manifest.add(DELETED + " " + relative(target));
                        deleted++;
                        removeEmptyFolders(target.getParent());
                    }
                    break;
            }
        }
        writeManifest(backup, changeSet.title(), manifest);
        return new Result(written, deleted, backup);
    }

    /**
     * Возвращает мод к состоянию до правки: созданные нами файлы удаляются, изменённые и удалённые
     * берутся из бэкапа. Одного бэкапа для этого мало — он не отличает «файла не было» от «не тронут».
     */
    public Result restore(Path backupDir) throws IOException {
        Path manifest = backupDir.resolve(MANIFEST);
        if (!Files.isRegularFile(manifest)) {
            throw new IOException("Это не точка отката, в ней нет " + MANIFEST + ": " + backupDir);
        }
        int written = 0;
        int deleted = 0;
        List<String> entries = entries(backupDir);
        // Сначала убираем всё созданное и только потом возвращаем прежнее: переименование — это
        // удаление одного имени и создание другого, и эти имена пересекаются. В один проход
        // возвращённый файл тут же удалялся бы как «созданный нами».
        for (String entry : entries) {
            if (entry.startsWith(NEW + " ") && Files.deleteIfExists(modDir.resolve(entry.substring(4)))) {
                deleted++;
            }
        }
        for (String entry : entries) {
            int space = entry.indexOf(' ');
            String kind = entry.substring(0, space);
            if (kind.equals(NEW)) {
                continue;
            }
            String relative = entry.substring(space + 1);
            Path saved = backupDir.resolve(relative);
            if (Files.isRegularFile(saved)) {
                Path target = modDir.resolve(relative);
                Files.createDirectories(target.getParent());
                Files.copy(saved, target, StandardCopyOption.REPLACE_EXISTING);
                written++;
            }
        }
        return new Result(written, deleted, backupDir);
    }

    /** Точки отката, свежие сверху: имя папки — это метка времени, поэтому хватает сортировки. */
    public List<Point> backups() throws IOException {
        Path root = modDir.resolve(BACKUP_DIR);
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        List<Point> points = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(root)) {
            for (Path dir : stream) {
                Path manifest = dir.resolve(MANIFEST);
                if (!Files.isRegularFile(manifest)) {
                    continue;                            // бэкап старого формата или чужая папка
                }
                List<String> lines = Files.readAllLines(manifest, StandardCharsets.UTF_8);
                String title = lines.isEmpty() ? "" : lines.get(0).replaceFirst("^#\\s*", "");
                points.add(new Point(dir, dir.getFileName().toString(), title, entries(dir).size()));
            }
        }
        points.sort(Comparator.comparing((Point point) -> point.stamp).reversed());
        return points;
    }

    /** Что вернёт откат: строки манифеста без заголовка, вида «NEW путь». */
    public static List<String> entries(Point point) throws IOException {
        return entries(point.dir);
    }

    private static List<String> entries(Path backupDir) throws IOException {
        List<String> entries = new ArrayList<>();
        for (String line : Files.readAllLines(backupDir.resolve(MANIFEST), StandardCharsets.UTF_8)) {
            if (!line.startsWith("#") && line.indexOf(' ') > 0) {
                entries.add(line);
            }
        }
        return entries;
    }

    /**
     * Убирает опустевшие папки вверх по дереву. После перекладки картинок иначе остаются десятки
     * пустых каталогов, а откат их не восстановит — пустую папку не во что записать.
     */
    private void removeEmptyFolders(Path folder) throws IOException {
        Path root = modDir.toAbsolutePath().normalize();
        Path at = folder == null ? null : folder.toAbsolutePath().normalize();
        while (at != null && at.startsWith(root) && !at.equals(root)) {
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(at)) {
                if (stream.iterator().hasNext()) {
                    return;
                }
            }
            Files.deleteIfExists(at);
            at = at.getParent();
        }
    }

    private String relative(Path target) {
        return modDir.relativize(target).toString().replace('\\', '/');
    }

    /** Манифест пишется всегда: правка, состоящая из одних новых файлов, тоже должна откатываться. */
    private void writeManifest(Path backup, String title, List<String> manifest) throws IOException {
        Files.createDirectories(backup);
        List<String> lines = new ArrayList<>();
        lines.add("# " + title);
        lines.addAll(manifest);
        Files.write(backup.resolve(MANIFEST), lines, StandardCharsets.UTF_8);
    }

    private void writeImage(Change change, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        if (change.picture() != null) {
            Images.writePng(change.picture(), target);   // вырезанная фигура, файла-исходника нет
            return;
        }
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
