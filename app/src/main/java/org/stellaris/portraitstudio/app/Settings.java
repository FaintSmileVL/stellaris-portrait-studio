package org.stellaris.portraitstudio.app;

import org.stellaris.portraitstudio.core.img.Models;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Что было выбрано в прошлый раз: игра, мод, соседи, язык, папки импорта и нарезки.
 * <p>
 * Хранится у приложения, а не в браузере, и причина в порте. Стенд поднимается на свободном порту,
 * то есть при каждом запуске адрес другой — а память браузера привязана к адресу целиком. Из-за
 * этого выбор терялся ровно там, где он дороже всего: мод, соседи и язык приходилось выставлять
 * заново каждый запуск.
 * <p>
 * Формат — строки {@code ключ=значение} в UTF-8, по одной на настройку: файл лежит рядом с
 * нейросетью в папке данных пользователя, и его должно быть видно глазами, а при желании
 * и поправимо блокнотом. Сломанный или недоступный файл — это просто «настроек нет»:
 * ради запомненной папки приложение падать не должно.
 */
public class Settings {
    private static final String FILE = "settings.txt";

    private final Path file;
    private final Map<String, String> values = new LinkedHashMap<>();

    public Settings() {
        this(Models.home().resolve(FILE));
    }

    /** @param file где хранить; отдельный конструктор нужен тестам, чтобы не трогать папку пользователя */
    public Settings(Path file) {
        this.file = file;
        load();
    }

    public Map<String, String> all() {
        return new LinkedHashMap<>(values);
    }

    public String get(String key) {
        return values.get(key);
    }

    /** Пустое значение стирает настройку: «ничего не выбрано» тоже надо уметь запомнить. */
    public synchronized void put(String key, String value) {
        if (key == null || key.isBlank()) {
            return;
        }
        if (value == null || value.isEmpty()) {
            values.remove(key);
        } else {
            values.put(key, value.replace("\n", " ").replace("\r", " "));
        }
        save();
    }

    private void load() {
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                int split = line.indexOf('=');
                if (split > 0 && !line.startsWith("#")) {
                    // делим по первому знаку: в путях Windows знака = не бывает, а в значениях бывает
                    values.put(line.substring(0, split).trim(), line.substring(split + 1));
                }
            }
        } catch (IOException ignored) {
            values.clear();                              // файл нечитаем — начинаем с чистого листа
        }
    }

    private void save() {
        List<String> lines = new ArrayList<>();
        lines.add("# Stellaris Portrait Studio: что было выбрано в прошлый раз.");
        values.forEach((key, value) -> lines.add(key + "=" + value));
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, lines, StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // не записалось — работать это не мешает, в следующий раз просто спросим заново
        }
    }
}
