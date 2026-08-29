package org.stellaris.portraitstudio.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Настройки переживают перезапуск — ради этого они и заведены: порт стенда каждый раз новый,
 * и память браузера обнулялась вместе с адресом.
 */
class SettingsTest {
    @TempDir
    Path dir;

    @Test
    void сохранённоеЧитаетсяСледующимЗапуском() {
        Settings first = new Settings(dir.resolve("settings.txt"));
        first.put("mod", "C:\\Users\\кто-то\\Documents\\Paradox Interactive\\Stellaris\\mod\\anime");
        first.put("lang", "ru");

        Settings second = new Settings(dir.resolve("settings.txt"));
        assertEquals("C:\\Users\\кто-то\\Documents\\Paradox Interactive\\Stellaris\\mod\\anime",
                second.get("mod"), "путь с кириллицей возвращается как был");
        assertEquals("ru", second.get("lang"));
    }

    @Test
    void пустоеЗначениеЗабываетНастройку() {
        Settings settings = new Settings(dir.resolve("settings.txt"));
        settings.put("mod", "D:\\mods\\one");
        settings.put("mod", "");

        assertNull(settings.get("mod"));
        assertNull(new Settings(dir.resolve("settings.txt")).get("mod"), "и после перезапуска тоже");
    }

    /** Значение с '=' внутри: делим по первому знаку, иначе путь вернулся бы обрезанным. */
    @Test
    void неЛомаетсяНаЗнакеРавенстваВЗначении() {
        Settings settings = new Settings(dir.resolve("settings.txt"));
        settings.put("import-from", "D:\\art\\set=2\\girls");

        assertEquals("D:\\art\\set=2\\girls",
                new Settings(dir.resolve("settings.txt")).get("import-from"));
    }

    @Test
    void испорченныйФайлНеМешаетРаботать() throws IOException {
        Path file = dir.resolve("settings.txt");
        Files.write(file, "мусор без знака равенства\n# комментарий\nlang=ja\n"
                .getBytes(StandardCharsets.UTF_8));

        Settings settings = new Settings(file);

        assertEquals("ja", settings.get("lang"), "разборные строки читаются, прочие пропускаются");
        settings.put("mod", "D:\\mods\\two");
        assertTrue(Files.exists(file));
    }

    @Test
    void переносСтрокиВЗначенииНеРазрываетФайл() {
        Settings settings = new Settings(dir.resolve("settings.txt"));
        settings.put("companions", "[\"a\",\n\"b\"]");

        assertEquals("[\"a\", \"b\"]", new Settings(dir.resolve("settings.txt")).get("companions"));
    }
}
