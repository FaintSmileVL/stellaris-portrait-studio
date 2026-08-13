package org.stellaris.portraitstudio.core;

import org.stellaris.portraitstudio.core.paradox.ParadoxNode;
import org.stellaris.portraitstudio.core.paradox.ParadoxParser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Мод на диске: папка плюс то, что написано в его descriptor.mod. */
public class ModEntry {
    /** Файл, по которому игра узнаёт мод: без него папка для неё просто папка. */
    public static final String DESCRIPTOR = "descriptor.mod";

    private final Path dir;
    private final String name;
    private final String version;
    private final String supportedVersion;
    private final String remoteFileId;
    private final boolean workshop;

    private ModEntry(Path dir, String name, String version, String supportedVersion,
                     String remoteFileId, boolean workshop) {
        this.dir = dir;
        this.name = name;
        this.version = version;
        this.supportedVersion = supportedVersion;
        this.remoteFileId = remoteFileId;
        this.workshop = workshop;
    }

    public static boolean isMod(Path dir) {
        return Files.isRegularFile(dir.resolve(DESCRIPTOR));
    }

    /** Читает descriptor.mod; возвращает null, если это не папка мода. */
    public static ModEntry read(Path dir, boolean workshop) {
        Path descriptor = dir.resolve(DESCRIPTOR);
        if (!isMod(dir)) {
            return null;
        }
        try {
            ParadoxNode root = ParadoxParser.parse(descriptor);
            String name = root.valueOf("name");
            return new ModEntry(dir,
                    name == null ? dir.getFileName().toString() : name,
                    root.valueOf("version"),
                    root.valueOf("supported_version"),
                    root.valueOf("remote_file_id"),
                    workshop);
        } catch (IOException e) {
            return null;
        }
    }

    public Path dir() {
        return dir;
    }

    public String name() {
        return name;
    }

    public String version() {
        return version;
    }

    /** Версия игры, под которую мод заявлен: расхождение с установленной — первый признак поломки. */
    public String supportedVersion() {
        return supportedVersion;
    }

    public String remoteFileId() {
        return remoteFileId;
    }

    public boolean isWorkshop() {
        return workshop;
    }

    /** Есть ли в моде портреты — только такие моды нам интересны. */
    public boolean hasPortraits() {
        return Files.isDirectory(dir.resolve(PortraitScanner.PORTRAITS_DIR));
    }

    @Override
    public String toString() {
        return name + " [" + dir + "]";
    }
}
