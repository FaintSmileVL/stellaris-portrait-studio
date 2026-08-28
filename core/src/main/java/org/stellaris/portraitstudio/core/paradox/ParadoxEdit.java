package org.stellaris.portraitstudio.core.paradox;

import java.util.List;

/**
 * Дописывает строки внутрь блока, не пересобирая файл.
 * <p>
 * Нужна там, где файл написан человеком: набор портретов мододел мог объявить рядом с другими,
 * с комментариями и своим отступом. Сгенерировать такой файл заново — значит стереть чужую работу,
 * поэтому дополнение находит нужный блок в тексте и вставляет строки перед его закрывающей скобкой,
 * а всё остальное остаётся байт в байт.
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

    /** Границы тела блока по пути ключей: {после скобки, закрывающая}. */
    private static int[] body(String text, List<String> path) {
        int from = 0;
        int to = text.length();
        int[] body = null;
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
                        return new int[]{j + 1, close};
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
