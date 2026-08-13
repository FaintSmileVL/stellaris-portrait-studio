package org.stellaris.portraitstudio.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ищет установленную игру и моды. Пользователь может указать пути руками, но в типовой установке
 * всё находится само.
 */
public class GameLocator {
    public static final String STELLARIS_APP_ID = "281990";

    private static final Pattern VDF_PATH = Pattern.compile("\"path\"\\s+\"([^\"]+)\"");
    private static final Pattern RAW_VERSION = Pattern.compile("\"rawVersion\"\\s*:\\s*\"([^\"]+)\"");

    /** Папки игры — обычно одна, но библиотек Steam может быть несколько. */
    public static List<Path> findGameDirs() {
        List<Path> found = new ArrayList<>();
        for (Path library : steamLibraries()) {
            Path game = library.resolve("steamapps").resolve("common").resolve("Stellaris");
            if (Files.isRegularFile(game.resolve("launcher-settings.json"))) {
                found.add(game);
            }
        }
        return found;
    }

    /** Версия установленной игры из launcher-settings.json, например {@code v4.4.6}. */
    public static String readGameVersion(Path gameDir) {
        try {
            String text = new String(Files.readAllBytes(gameDir.resolve("launcher-settings.json")),
                    StandardCharsets.UTF_8);
            Matcher matcher = RAW_VERSION.matcher(text);
            return matcher.find() ? matcher.group(1) : null;
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * Моды из локальной папки Paradox — только те, где есть портреты. Это единственные моды,
     * которые имеет смысл править: подписка из мастерской живёт в папке, которую перезаписывает Steam.
     */
    public static List<ModEntry> findLocalMods() {
        List<ModEntry> mods = new ArrayList<>();
        collectMods(localModsDir(), false, mods);
        return mods;
    }

    /** Моды мастерской с портретами — годятся как образец или как соседний мод, но не для правки. */
    public static List<ModEntry> findWorkshopMods() {
        List<ModEntry> mods = new ArrayList<>();
        for (Path library : steamLibraries()) {
            Path workshop = library.resolve("steamapps").resolve("workshop")
                    .resolve("content").resolve(STELLARIS_APP_ID);
            collectMods(workshop, true, mods);
        }
        return mods;
    }

    /** Локальная папка модов — она же папка публикации в мастерскую. */
    public static Path localModsDir() {
        String home = System.getProperty("user.home");
        if (isWindows()) {
            return Paths.get(home, "Documents", "Paradox Interactive", "Stellaris", "mod");
        }
        if (isMac()) {
            return Paths.get(home, "Documents", "Paradox Interactive", "Stellaris", "mod");
        }
        return Paths.get(home, ".local", "share", "Paradox Interactive", "Stellaris", "mod");
    }

    private static void collectMods(Path dir, boolean workshop, List<ModEntry> into) {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path path : stream) {
                if (!Files.isDirectory(path)) {
                    continue;
                }
                ModEntry mod = ModEntry.read(path, workshop);
                if (mod != null && mod.hasPortraits()) {
                    into.add(mod);
                }
            }
        } catch (IOException ignored) {
            // недоступная папка — просто нечего добавить
        }
    }

    /** Корни библиотек Steam: основной каталог плюс всё, что перечислено в libraryfolders.vdf. */
    public static List<Path> steamLibraries() {
        Set<Path> libraries = new LinkedHashSet<>();
        for (Path steam : steamRoots()) {
            libraries.add(steam);
            Path vdf = steam.resolve("steamapps").resolve("libraryfolders.vdf");
            if (!Files.isRegularFile(vdf)) {
                continue;
            }
            try {
                String text = new String(Files.readAllBytes(vdf), StandardCharsets.UTF_8);
                Matcher matcher = VDF_PATH.matcher(text);
                while (matcher.find()) {
                    libraries.add(Paths.get(matcher.group(1).replace("\\\\", "\\")));
                }
            } catch (IOException ignored) {
                // повреждённый vdf не должен ронять поиск
            }
        }
        return new ArrayList<>(libraries);
    }

    private static List<Path> steamRoots() {
        List<Path> roots = new ArrayList<>();
        String home = System.getProperty("user.home");
        if (isWindows()) {
            String fromRegistry = queryRegistry();
            if (fromRegistry != null) {
                roots.add(Paths.get(fromRegistry));
            }
            roots.add(Paths.get("C:", "Program Files (x86)", "Steam"));
            roots.add(Paths.get("C:", "Program Files", "Steam"));
        } else if (isMac()) {
            roots.add(Paths.get(home, "Library", "Application Support", "Steam"));
        } else {
            roots.add(Paths.get(home, ".steam", "steam"));
            roots.add(Paths.get(home, ".local", "share", "Steam"));
            roots.add(Paths.get(home, ".var", "app", "com.valvesoftware.Steam", "data", "Steam"));
        }
        List<Path> existing = new ArrayList<>();
        for (Path root : roots) {
            if (Files.isDirectory(root)) {
                existing.add(root);
            }
        }
        return existing;
    }

    /** SteamPath из реестра: единственный надёжный способ найти Steam, переставленный на другой диск. */
    private static String queryRegistry() {
        try {
            Process process = new ProcessBuilder("reg", "query",
                    "HKCU\\Software\\Valve\\Steam", "/v", "SteamPath")
                    .redirectErrorStream(true).start();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    int marker = line.indexOf("REG_SZ");
                    if (marker >= 0) {
                        return line.substring(marker + 6).trim().replace('/', '\\');
                    }
                }
            }
            process.waitFor();
        } catch (Exception ignored) {
            // нет реестра или доступа — останутся стандартные пути
        }
        return null;
    }

    private static boolean isWindows() {
        return osName().contains("win");
    }

    private static boolean isMac() {
        return osName().contains("mac");
    }

    private static String osName() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
    }
}
