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
 * Интерфейс проверить сборкой нельзя: опечатка в имени элемента ничего не ломает при запуске,
 * просто кнопка перестаёт работать. Здесь сверяются имена, которыми страница и сценарий связаны.
 */
class PageWiringTest {
    private static final Pattern LOOKUP = Pattern.compile("\\$\\('#([A-Za-z0-9_-]+)'\\)");
    private static final Pattern ELEMENT_ID = Pattern.compile("id=\"([A-Za-z0-9_-]+)\"");
    private static final Pattern CREATED_ID = Pattern.compile("\\.id = '([A-Za-z0-9_-]+)'");

    @Test
    void everyElementTheScriptAsksForExistsOnThePage() throws IOException {
        Set<String> onPage = matches(ELEMENT_ID, read("/web/index.html"));
        String script = read("/web/app.js");
        onPage.addAll(matches(CREATED_ID, script));      // часть элементов создаёт сам сценарий

        List<String> unknown = new ArrayList<>();
        for (String id : matches(LOOKUP, script)) {
            if (!onPage.contains(id)) {
                unknown.add(id);
            }
        }
        assertEquals(List.of(), unknown, "сценарий обращается к элементам, которых нет на странице");
    }

    @Test
    void everyTranslatedElementNamesAKeyTheDictionaryHas() throws IOException {
        Set<String> keys = matches(Pattern.compile("\"([^\"]+)\"\\s*:"), read("/web/i18n/en.json"));
        Set<String> used = matches(Pattern.compile("data-(?:i18n|tip)=\"([^\"]+)\""), read("/web/index.html"));

        List<String> unknown = new ArrayList<>();
        for (String key : used) {
            if (!keys.contains(key)) {
                unknown.add(key);
            }
        }
        assertEquals(List.of(), unknown, "страница просит строки, которых нет в словаре");
    }

    /**
     * Выбранные игра и мод — это найденные записи целиком, а не пути к ним. Обращение к полю,
     * которого у записи нет, роняет обработчик молча: кнопка «Обзор» на вкладке нарезки так и
     * не работала с самого её появления, потому что путь брали из {@code state.mod} напрямую.
     */
    @Test
    void scriptReadsOnlyFieldsTheServerSendsForGameAndMod() throws IOException {
        String script = read("/web/app.js");
        // ровно то, что кладёт Api.describe и Api.locate; появится новое поле — дописать сюда
        Set<String> sent = Set.of("path", "name", "version", "supported", "workshop");

        List<String> unknown = new ArrayList<>();
        Matcher matcher = Pattern.compile("state\\.(?:mod|game)\\.(\\w+)").matcher(script);
        while (matcher.find()) {
            if (!sent.contains(matcher.group(1))) {
                unknown.add(matcher.group());
            }
        }
        assertEquals(List.of(), unknown, "сценарий читает у мода или игры поля, которых сервер не шлёт");
    }

    @Test
    void scriptCarriesNoDeadCodeAfterReturn() throws IOException {
        // именно так однажды пропала панель плана: строки уехали за return и молча перестали работать
        List<String> lines = List.of(read("/web/app.js").split("\n"));
        List<String> dead = new ArrayList<>();
        for (int at = 0; at + 1 < lines.size(); at++) {
            String line = lines.get(at).trim();
            String next = lines.get(at + 1).trim();
            boolean plainReturn = line.equals("return;") || line.startsWith("return ") && line.endsWith(";");
            boolean nextIsCode = !next.isEmpty() && !next.startsWith("}") && !next.startsWith("//")
                    && !next.startsWith("*") && !next.startsWith("/*");
            if (plainReturn && nextIsCode) {
                dead.add("строка " + (at + 2) + ": " + next);
            }
        }
        assertTrue(dead.isEmpty(), "код после return: " + dead);
    }

    private static Set<String> matches(Pattern pattern, String text) {
        Set<String> found = new LinkedHashSet<>();
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            found.add(matcher.group(1));
        }
        return found;
    }

    private static String read(String resource) throws IOException {
        try (InputStream stream = PageWiringTest.class.getResourceAsStream(resource)) {
            assertNotNull(stream, "нет ресурса " + resource);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
