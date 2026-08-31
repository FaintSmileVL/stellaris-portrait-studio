package org.stellaris.portraitstudio.core.ops;

import org.stellaris.portraitstudio.core.PortraitScanner;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Переименовывает папки картинок, чьи имена совпадают с ванильными во всём, кроме регистра.
 * <p>
 * Windows не различает {@code AQUATIC} и {@code aquatic}, а движок различает: он видит два разных
 * пути и оба принимает за настоящие. Ванильные текстуры, модели и меши регистрируются дважды, и
 * лог заполняется «Duplicate texture», «Duplicate of ... entity», «a 3d-type ... already exists» —
 * на живом моде таких строк набралось 370.
 * <p>
 * Имена дала перекладка ({@link Reorganizer}): она называет папки по классу вида — MAM, ROBOT,
 * AQUATIC, — и три из них совпали с ванильными папками портретов. Сама перекладка теперь такие
 * имена обходит, а это — уборка того, что уже разложено.
 */
public class FolderClashFixer {
    /** Подчёркивание впереди: имя остаётся узнаваемым, а с ванильным больше не сходится. */
    private static final String PREFIX = "_";
    private static final String PORTRAITS = "gfx/models/portraits";

    private final Path gameDir;
    private final Path modDir;

    public FolderClashFixer(Path gameDir, Path modDir) {
        this.gameDir = gameDir;
        this.modDir = modDir;
    }

    /** Папки мода, которые движок спутает с ванильными: имя -> безопасное имя. */
    public static Map<String, String> clashes(Path gameDir, Path modDir) throws IOException {
        Map<String, String> found = new LinkedHashMap<>();
        Set<String> vanilla = folders(gameDir);
        Set<String> mine = folders(modDir);
        for (String folder : mine) {
            for (String other : vanilla) {
                // точное совпадение — это дополнение ванильной папки, движку оно понятно
                if (!folder.equals(other) && folder.equalsIgnoreCase(other)) {
                    found.put(folder, safeName(folder, mine, vanilla));
                    break;
                }
            }
        }
        return found;
    }

    public ChangeSet plan() throws IOException {
        ChangeSet changeSet = new ChangeSet("Переименование папок, спорящих с ванильными");
        Map<String, String> clashes = clashes(gameDir, modDir);
        if (clashes.isEmpty()) {
            return changeSet.note("Папок, которые движок спутает с ванильными, нет");
        }

        Map<String, String> moves = new LinkedHashMap<>();
        for (Map.Entry<String, String> clash : clashes.entrySet()) {
            Path from = modDir.resolve(PORTRAITS).resolve(clash.getKey());
            try (Stream<Path> walk = Files.walk(from)) {
                for (Path file : (Iterable<Path>) walk.filter(Files::isRegularFile)::iterator) {
                    String inside = from.relativize(file).toString().replace('\\', '/');
                    moves.put(PORTRAITS + "/" + clash.getKey() + "/" + inside,
                            PORTRAITS + "/" + clash.getValue() + "/" + inside);
                }
            }
            changeSet.note(clash.getKey() + " -> " + clash.getValue()
                    + ": ванильная папка называется так же, отличается только регистром");
        }
        if (moves.isEmpty()) {
            return changeSet.note("Спорные папки есть, но картинок в них нет");
        }

        // пути в правилах переписываем по папке целиком: имён внутри неё бывают тысячи
        for (Path file : rules()) {
            String before = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            String after = before;
            for (Map.Entry<String, String> clash : clashes.entrySet()) {
                after = after.replace(PORTRAITS + "/" + clash.getKey() + "/",
                        PORTRAITS + "/" + clash.getValue() + "/");
            }
            if (!after.equals(before)) {
                changeSet.add(Change.text(file, after));
            }
        }
        for (Map.Entry<String, String> move : moves.entrySet()) {
            Path from = modDir.resolve(move.getKey());
            changeSet.add(Change.image(modDir.resolve(move.getValue()), from, 0));
            changeSet.add(Change.delete(from));
        }
        changeSet.note("Картинок переедет: " + moves.size());
        changeSet.note("Игра перестанет считать ванильные текстуры и модели объявленными дважды");
        return changeSet;
    }

    /** Имя, которого нет ни у мода, ни у игры ни в каком регистре. */
    private static String safeName(String folder, Set<String> mine, Set<String> vanilla) {
        String candidate = PREFIX + folder;
        while (taken(candidate, mine) || taken(candidate, vanilla)) {
            candidate = PREFIX + candidate;
        }
        return candidate;
    }

    private static boolean taken(String name, Set<String> folders) {
        return folders.stream().anyMatch(folder -> folder.equalsIgnoreCase(name));
    }

    private static Set<String> folders(Path root) throws IOException {
        Set<String> names = new LinkedHashSet<>();
        Path dir = root.resolve(PORTRAITS);
        if (!Files.isDirectory(dir)) {
            return names;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path path : stream) {
                if (Files.isDirectory(path)) {
                    names.add(path.getFileName().toString());
                }
            }
        }
        return names;
    }

    private List<Path> rules() throws IOException {
        List<Path> files = new ArrayList<>();
        Path dir = modDir.resolve(PortraitScanner.PORTRAITS_DIR);
        if (!Files.isDirectory(dir)) {
            return files;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.txt")) {
            stream.forEach(files::add);
        }
        return files;
    }
}
