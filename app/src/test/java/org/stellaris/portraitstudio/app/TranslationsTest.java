package org.stellaris.portraitstudio.app;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Перевод, где не хватает строки, молча показывает английскую — заметить это глазами почти нельзя,
 * поэтому словари сверяются здесь.
 */
class TranslationsTest {
    private static final List<String> LANGUAGES =
            List.of("en", "ru", "de", "es", "fr", "pt", "pt-BR", "ja", "ko", "zh-CN");

    /** Ключи достаём разбором строк вида "ключ": — JSON-библиотеки в приложении нет и не нужно. */
    private static final Pattern KEY = Pattern.compile("\"([^\"]+)\"\\s*:");

    @Test
    void everyLanguageAnswersTheSameKeys() throws IOException {
        Set<String> english = keysOf("en");
        assertTrue(english.size() > 100, "английский словарь подозрительно мал: " + english.size());

        for (String language : LANGUAGES) {
            Set<String> keys = keysOf(language);
            List<String> missing = new ArrayList<>(english);
            missing.removeAll(keys);
            List<String> extra = new ArrayList<>(keys);
            extra.removeAll(english);

            assertEquals(List.of(), missing, language + ": не хватает строк");
            assertEquals(List.of(), extra, language + ": строки, которых нет в английском");
        }
    }

    @Test
    void listedLanguagesHaveFiles() {
        for (String language : LANGUAGES) {
            assertNotNull(resource(language), "нет файла перевода для " + language);
        }
    }

    private static Set<String> keysOf(String language) throws IOException {
        try (InputStream stream = resource(language)) {
            assertNotNull(stream, "нет файла перевода для " + language);
            String text = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            Set<String> keys = new LinkedHashSet<>();
            Matcher matcher = KEY.matcher(text);
            while (matcher.find()) {
                keys.add(matcher.group(1));
            }
            return keys;
        }
    }

    private static InputStream resource(String language) {
        return TranslationsTest.class.getResourceAsStream("/web/i18n/" + language + ".json");
    }
}
