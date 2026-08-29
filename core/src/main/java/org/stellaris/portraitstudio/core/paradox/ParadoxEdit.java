package org.stellaris.portraitstudio.core.paradox;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Правит блоки внутри написанного файла, не пересобирая его: дописывает строки, меняет значения
 * и вырезает лишнее.
 * <p>
 * Нужна там, где файл написан человеком: набор портретов мододел мог объявить рядом с другими,
 * с комментариями и своим отступом. Сгенерировать такой файл заново — значит стереть чужую работу,
 * поэтому правка находит нужный блок в тексте и трогает только его, а всё остальное остаётся
 * байт в байт.
 */
public final class ParadoxEdit {
    private static final String OPERATORS = "=<>!?";

    private ParadoxEdit() {
    }

    /**
     * @param path  путь из ключей блоков: {@code ["neko", "portraits"]}
     * @param lines что дописать в конец блока; отступ берётся у последней строки внутри него
     * @return новый текст или null, если такого блока в файле нет
     */
    public static String appendToBlock(String text, List<String> path, List<String> lines) {
        int[] body = body(text, path);
        if (body == null) {
            return null;
        }
        int from = body[0];
        int close = body[1];
        if (!text.substring(from, close).contains("\n")) {
            // блок записан в одну строку — дописываем в неё же: строка, поставленная перед ней,
            // ушла бы на уровень выше, и add оказался бы не в контексте, а рядом с ним
            String inline = String.join(" ", lines);
            String space = close > from && !Character.isWhitespace(text.charAt(close - 1)) ? " " : "";
            return text.substring(0, close) + space + inline + " " + text.substring(close);
        }
        String indent = indentInside(text, from, close);
        StringBuilder inserted = new StringBuilder();
        for (String line : lines) {
            inserted.append(indent).append(line).append("\n");
        }
        // перед закрывающей скобкой обычно стоит её собственный отступ — вставляем до него
        int at = lineStart(text, close);
        return text.substring(0, at) + inserted + text.substring(at);
    }

    /**
     * То же, но в начало блока: порядок имён в наборе — это порядок в интерфейсе игры, поэтому
     * главному портрету место первым, а не последним.
     */
    public static String prependToBlock(String text, List<String> path, List<String> lines) {
        int[] body = body(text, path);
        if (body == null) {
            return null;
        }
        int from = body[0];
        int close = body[1];
        if (!text.substring(from, close).contains("\n")) {
            String inline = String.join(" ", lines);
            String space = text.charAt(from) == ' ' ? "" : " ";
            return text.substring(0, from) + space + inline + " " + text.substring(from);
        }
        String indent = indentInside(text, from, close);
        StringBuilder inserted = new StringBuilder();
        for (String line : lines) {
            inserted.append(indent).append(line).append("\n");
        }
        int at = text.indexOf('\n', from) + 1;              // сразу после строки с открывающей скобкой
        return text.substring(0, at) + inserted + text.substring(at);
    }

    /**
     * Меняет значение простого поля внутри блока — {@code default = имя} у portrait_group.
     *
     * @return новый текст; null, если блока или поля в нём нет
     */
    public static String replaceValue(String text, List<String> path, String key, String value) {
        int[] body = body(text, path);
        if (body == null) {
            return null;
        }
        int[] span = valueSpan(text, body[0], body[1], key);
        return span == null ? null
                : text.substring(0, span[0]) + value + text.substring(span[1]);
    }

    /**
     * Вырезает блок {@code ключ = { ... }} целиком — вместе со строкой, на которой он стоял.
     * <p>
     * Так снимается сделанное: группа перехваченного слота, объявление портрета, свой набор мода.
     * Файл при этом не пересобирается: если рядом лежит чужая работа, она остаётся как была.
     *
     * @param path путь из ключей блоков-родителей; пустой — искать на верхнем уровне файла
     * @return новый текст; null, если такого блока нет
     */
    public static String removeBlock(String text, List<String> path, String key) {
        int[] body = body(text, path);
        if (body == null) {
            return null;
        }
        int[] span = blockSpan(text, body[0], body[1], key);
        return span == null ? null : cut(text, List.of(new int[]{span[0], span[2] + 1}));
    }

    /**
     * Убирает имена из списков внутри блока — везде, где они лежат одиночными элементами.
     * <p>
     * Обходит и вложенные блоки: список портретов слота лежит на три уровня вглубь группы
     * ({@code species = { set = { portraits = { ... } } }}), а у своего набора — прямо в нём.
     * Ключи и значения вида {@code default = имя} не трогаются: они не элементы списка, и снимать
     * их надо осмысленно, а не заодно.
     *
     * @return новый текст; null, если блока нет. Текст без единого совпадения возвращается как был
     */
    public static String removeNames(String text, List<String> path, Collection<String> names) {
        int[] body = body(text, path);
        if (body == null) {
            return null;
        }
        List<int[]> spans = new ArrayList<>();
        collectNames(text, body[0], body[1], names, spans);
        return cut(text, spans);
    }

    /**
     * Границы тела блока по пути ключей: {после скобки, закрывающая}. Пустой путь — весь файл:
     * на верхнем уровне лежат и {@code portraits}, и объявления наборов.
     */
    private static int[] body(String text, List<String> path) {
        int from = 0;
        int to = text.length();
        int[] body = new int[]{0, text.length()};
        for (String key : path) {
            body = blockBody(text, from, to, key);
            if (body == null) {
                return null;
            }
            from = body[0];
            to = body[1];
        }
        return body;
    }

    /** Границы значения поля {@code key = value} на текущем уровне. */
    private static int[] valueSpan(String text, int from, int to, String key) {
        int i = from;
        while (i < to) {
            i = skipSpace(text, i, to);
            if (i >= to || text.charAt(i) == '}') {
                return null;
            }
            char c = text.charAt(i);
            if (c == '{') {
                int close = matchBrace(text, i, to);
                i = close < 0 ? to : close + 1;
                continue;
            }
            if (OPERATORS.indexOf(c) >= 0) {
                i++;
                continue;
            }
            int wordEnd = wordEnd(text, i, to);
            String word = unquote(text.substring(i, wordEnd));
            int j = skipSpace(text, wordEnd, to);
            if (j < to && OPERATORS.indexOf(text.charAt(j)) >= 0) {
                while (j < to && OPERATORS.indexOf(text.charAt(j)) >= 0) {
                    j++;
                }
                j = skipSpace(text, j, to);
                if (j < to && text.charAt(j) == '{') {
                    int close = matchBrace(text, j, to);
                    i = close < 0 ? to : close + 1;
                    continue;
                }
                int end = wordEnd(text, j, to);
                if (word.equals(key)) {
                    return new int[]{j, end};
                }
                i = end;
                continue;
            }
            i = wordEnd;
        }
        return null;
    }

    /** Границы тела блока {@code key = { ... }} на текущем уровне: {после скобки, закрывающая}. */
    private static int[] blockBody(String text, int from, int to, String key) {
        int[] span = blockSpan(text, from, to, key);
        return span == null ? null : new int[]{span[1] + 1, span[2]};
    }

    /**
     * Границы блока {@code key = { ... }} целиком: {начало ключа, открывающая, закрывающая}.
     * Вставке хватает тела, а вырезанию нужен и сам ключ — иначе от блока останется его имя.
     */
    private static int[] blockSpan(String text, int from, int to, String key) {
        int i = from;
        while (i < to) {
            i = skipSpace(text, i, to);
            if (i >= to) {
                return null;
            }
            char c = text.charAt(i);
            if (c == '}') {
                return null;
            }
            if (c == '{') {                                 // безымянный блок: перешагиваем целиком
                int close = matchBrace(text, i, to);
                i = close < 0 ? to : close + 1;
                continue;
            }
            if (OPERATORS.indexOf(c) >= 0) {
                i++;
                continue;
            }
            int wordEnd = wordEnd(text, i, to);
            String word = unquote(text.substring(i, wordEnd));
            int j = skipSpace(text, wordEnd, to);
            if (j < to && OPERATORS.indexOf(text.charAt(j)) >= 0) {
                while (j < to && OPERATORS.indexOf(text.charAt(j)) >= 0) {
                    j++;
                }
                j = skipSpace(text, j, to);
                if (j < to && text.charAt(j) == '{') {
                    int close = matchBrace(text, j, to);
                    if (close < 0) {
                        return null;
                    }
                    if (word.equals(key)) {
                        return new int[]{i, j, close};
                    }
                    i = close + 1;
                    continue;
                }
                i = j < to ? wordEnd(text, j, to) : to;     // ключ = значение
                continue;
            }
            i = wordEnd;                                    // одиночный элемент списка
        }
        return null;
    }

    /**
     * Места, где перечисленные имена лежат одиночными элементами списков, — по всему поддереву.
     * Ключи ({@code neko_00 = { ... }}) и значения ({@code default = neko_00}) сюда не попадают:
     * снаружи они выглядят так же, но значат другое.
     */
    private static void collectNames(String text, int from, int to, Collection<String> names,
                                     List<int[]> found) {
        int i = from;
        while (i < to) {
            i = skipSpace(text, i, to);
            if (i >= to || text.charAt(i) == '}') {
                return;
            }
            char c = text.charAt(i);
            if (c == '{') {
                int close = matchBrace(text, i, to);
                if (close < 0) {
                    return;
                }
                collectNames(text, i + 1, close, names, found);
                i = close + 1;
                continue;
            }
            if (OPERATORS.indexOf(c) >= 0) {
                i++;
                continue;
            }
            int wordEnd = wordEnd(text, i, to);
            int j = skipSpace(text, wordEnd, to);
            if (j < to && OPERATORS.indexOf(text.charAt(j)) >= 0) {
                while (j < to && OPERATORS.indexOf(text.charAt(j)) >= 0) {
                    j++;
                }
                j = skipSpace(text, j, to);
                if (j < to && text.charAt(j) == '{') {
                    int close = matchBrace(text, j, to);
                    if (close < 0) {
                        return;
                    }
                    collectNames(text, j + 1, close, names, found);
                    i = close + 1;
                    continue;
                }
                i = j < to ? wordEnd(text, j, to) : to;     // ключ = значение
                continue;
            }
            if (names.contains(unquote(text.substring(i, wordEnd)))) {
                found.add(new int[]{i, wordEnd});
            }
            i = wordEnd;
        }
    }

    /**
     * Вырезает куски текста, начиная с последнего: строка, на которой после этого не осталось
     * ничего, кроме отступа, уходит целиком — иначе от списка остаются пустые строки, а от
     * вырезанного имени внутри строки — двойной пробел.
     */
    private static String cut(String text, List<int[]> spans) {
        StringBuilder out = new StringBuilder(text);
        List<int[]> ordered = new ArrayList<>(spans);
        ordered.sort((a, b) -> Integer.compare(b[0], a[0]));
        for (int[] span : ordered) {
            out.delete(span[0], span[1]);
            int start = span[0];
            while (start > 0 && out.charAt(start - 1) != '\n') {
                start--;
            }
            int end = start;
            while (end < out.length() && out.charAt(end) != '\n') {
                end++;
            }
            if (out.substring(start, end).trim().isEmpty()) {
                out.delete(start, Math.min(end + 1, out.length()));
            } else if (span[0] > start && span[0] < out.length()
                    && space(out.charAt(span[0] - 1)) && space(out.charAt(span[0]))) {
                out.deleteCharAt(span[0]);                  // соседи сомкнулись — лишний пробел долой
            }
        }
        return out.toString();
    }

    private static boolean space(char c) {
        return c == ' ' || c == '\t';
    }

    /** Отступ последней непустой строки внутри блока — новые строки встают вровень с прежними. */
    private static String indentInside(String text, int from, int close) {
        int i = close - 1;
        while (i > from) {
            int start = lineStart(text, i);
            String line = text.substring(start, Math.min(i + 1, close));
            if (!line.trim().isEmpty()) {
                StringBuilder indent = new StringBuilder();
                for (int k = start; k < text.length() && (text.charAt(k) == ' ' || text.charAt(k) == '\t'); k++) {
                    indent.append(text.charAt(k));
                }
                return indent.toString();
            }
            if (start == 0) {
                break;
            }
            i = start - 1;
        }
        return "\t";
    }

    private static int lineStart(String text, int at) {
        int start = text.lastIndexOf('\n', Math.max(at - 1, 0));
        return start < 0 ? 0 : start + 1;
    }

    private static int matchBrace(String text, int open, int to) {
        int depth = 0;
        int i = open;
        while (i < to) {
            char c = text.charAt(i);
            if (c == '#') {
                i = endOfLine(text, i, to);
                continue;
            }
            if (c == '"') {
                i = endOfQuoted(text, i, to);
                continue;
            }
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
            i++;
        }
        return -1;
    }

    private static int skipSpace(String text, int i, int to) {
        while (i < to) {
            char c = text.charAt(i);
            if (c == '#') {
                i = endOfLine(text, i, to);
            } else if (Character.isWhitespace(c)) {
                i++;
            } else {
                return i;
            }
        }
        return to;
    }

    private static int endOfLine(String text, int i, int to) {
        while (i < to && text.charAt(i) != '\n') {
            i++;
        }
        return i;
    }

    private static int endOfQuoted(String text, int i, int to) {
        i++;
        while (i < to && text.charAt(i) != '"') {
            i++;
        }
        return Math.min(i + 1, to);
    }

    private static int wordEnd(String text, int i, int to) {
        if (text.charAt(i) == '"') {
            return endOfQuoted(text, i, to);
        }
        while (i < to) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c) || c == '{' || c == '}' || c == '#' || OPERATORS.indexOf(c) >= 0) {
                return i;
            }
            i++;
        }
        return to;
    }

    private static String unquote(String word) {
        return word.length() > 1 && word.startsWith("\"") && word.endsWith("\"")
                ? word.substring(1, word.length() - 1) : word;
    }
}
