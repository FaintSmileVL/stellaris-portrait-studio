package org.stellaris.portraitstudio.core.paradox;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * @author : faint
 * @date : 13.08.2026
 * Разбирает скриптовый формат Paradox с учётом вложенности: комментарии, кавычки,
 * операторы сравнения в триггерах и списки без ключей.
 */
public class ParadoxParser {
    private static final String OPERATORS = "=<>!?";

    private final List<Token> tokens;
    private int pos;

    private ParadoxParser(List<Token> tokens) {
        this.tokens = tokens;
    }

    public static ParadoxNode parse(Path file) throws IOException {
        return parseText(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
    }

    /** Разбор текста, который ещё не лёг на диск: так проверяется готовящаяся правка файла. */
    public static ParadoxNode parseText(String text) {
        if (!text.isEmpty() && text.charAt(0) == '﻿') {   // BOM встречается в файлах игры
            text = text.substring(1);
        }
        return new ParadoxParser(tokenize(text)).parseBlockBody(ParadoxNode.block(null));
    }

    private ParadoxNode parseBlockBody(ParadoxNode parent) {
        while (pos < tokens.size()) {
            Token token = tokens.get(pos);
            if (token.type == TokenType.CLOSE) {
                pos++;
                return parent;
            }
            if (token.type == TokenType.OPEN) {                 // безымянный вложенный блок
                pos++;
                ParadoxNode nested = ParadoxNode.block(null);
                parseBlockBody(nested);
                parent.add(nested);
                continue;
            }
            if (token.type == TokenType.OPERATOR) {             // мусорный оператор без ключа
                pos++;
                continue;
            }

            pos++;
            Token next = pos < tokens.size() ? tokens.get(pos) : null;
            if (next != null && next.type == TokenType.OPERATOR) {
                while (pos < tokens.size() && tokens.get(pos).type == TokenType.OPERATOR) {
                    pos++;                                      // "ship? = {" даёт два оператора подряд
                }
                Token valueToken = pos < tokens.size() ? tokens.get(pos) : null;
                if (valueToken == null) {
                    break;
                }
                if (valueToken.type == TokenType.OPEN) {
                    pos++;
                    ParadoxNode block = ParadoxNode.block(token.text);
                    parseBlockBody(block);
                    parent.add(block);
                } else {
                    pos++;
                    parent.add(new ParadoxNode(token.text, valueToken.text, valueToken.quoted));
                }
            } else {
                parent.add(new ParadoxNode(null, token.text, token.quoted));   // элемент списка
            }
        }
        return parent;
    }

    private static List<Token> tokenize(String text) {
        List<Token> tokens = new ArrayList<>();
        int i = 0;
        int length = text.length();
        while (i < length) {
            char c = text.charAt(i);
            if (c == '#') {
                while (i < length && text.charAt(i) != '\n') {
                    i++;
                }
            } else if (Character.isWhitespace(c)) {
                i++;
            } else if (c == '{') {
                tokens.add(new Token(TokenType.OPEN, "{", false));
                i++;
            } else if (c == '}') {
                tokens.add(new Token(TokenType.CLOSE, "}", false));
                i++;
            } else if (c == '"') {
                int end = text.indexOf('"', i + 1);
                if (end < 0) {
                    end = length - 1;
                }
                tokens.add(new Token(TokenType.WORD, text.substring(i + 1, end), true));
                i = end + 1;
            } else if (OPERATORS.indexOf(c) >= 0) {
                int start = i;
                while (i < length && OPERATORS.indexOf(text.charAt(i)) >= 0) {
                    i++;
                }
                tokens.add(new Token(TokenType.OPERATOR, text.substring(start, i), false));
            } else {
                int start = i;
                while (i < length && !Character.isWhitespace(text.charAt(i))
                        && "{}\"#".indexOf(text.charAt(i)) < 0
                        && OPERATORS.indexOf(text.charAt(i)) < 0) {
                    i++;
                }
                if (i == start) {                              // одиночный непечатный символ
                    i++;
                    continue;
                }
                tokens.add(new Token(TokenType.WORD, text.substring(start, i), false));
            }
        }
        return tokens;
    }

    private enum TokenType {WORD, OPEN, CLOSE, OPERATOR}

    private static class Token {
        final TokenType type;
        final String text;
        final boolean quoted;

        Token(TokenType type, String text, boolean quoted) {
            this.type = type;
            this.text = text;
            this.quoted = quoted;
        }
    }
}
