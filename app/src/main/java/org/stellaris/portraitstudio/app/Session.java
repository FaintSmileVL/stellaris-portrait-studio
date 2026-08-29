package org.stellaris.portraitstudio.app;

import org.stellaris.portraitstudio.core.ops.ChangeSet;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Что выбрано в текущем запуске и какие планы изменений ждут подтверждения. */
public class Session {
    /** Префикс файлов, которые генерирует утилита: по нему их легко найти и удалить. */
    public static final String FILE_PREFIX = "zz_sps_";

    /** Выбор прошлого запуска: живёт файлом у приложения, потому что порт стенда каждый раз новый. */
    private final Settings settings = new Settings();

    private volatile Path gameDir;
    private volatile Path modDir;
    /** Моды, которые грузятся вместе с выбранным: их портреты тоже закрывают слоты. */
    private volatile List<Path> companions = List.of();
    /** Папка, которую пользователь открыл для импорта: только из неё показываем чужие картинки. */
    private volatile Path importDir;

    private final Map<String, ChangeSet> plans = new ConcurrentHashMap<>();
    /** Куда правка ляжет, если это не сам мод: нарезку складывают и в стороннюю папку. */
    private final Map<String, Path> bases = new ConcurrentHashMap<>();
    private final AtomicInteger planCounter = new AtomicInteger();

    public Settings settings() {
        return settings;
    }

    public Path gameDir() {
        return gameDir;
    }

    public Path modDir() {
        return modDir;
    }

    public List<Path> companions() {
        return companions;
    }

    public void select(Path gameDir, Path modDir, List<Path> companions) {
        this.gameDir = gameDir;
        this.modDir = modDir;
        this.companions = List.copyOf(companions);
    }

    public Path importDir() {
        return importDir;
    }

    /** Разрешает показывать миниатюры из этой папки — одной, той, что открыта на вкладке импорта. */
    public void openForImport(Path dir) {
        this.importDir = dir;
    }

    public boolean ready() {
        return gameDir != null && modDir != null;
    }

    /** Кладёт план в ожидание подтверждения и возвращает его идентификатор. */
    public String remember(ChangeSet changeSet) {
        return remember(changeSet, null);
    }

    /** @param base папка, относительно которой правка применяется и откатывается; null — сам мод */
    public String remember(ChangeSet changeSet, Path base) {
        String id = "plan-" + planCounter.incrementAndGet();
        plans.put(id, changeSet);
        if (base != null) {
            bases.put(id, base);
        }
        return id;
    }

    public ChangeSet plan(String id) {
        return plans.get(id);
    }

    public Path base(String id) {
        return bases.getOrDefault(id, modDir);
    }

    public void forget(String id) {
        plans.remove(id);
        bases.remove(id);
    }
}
