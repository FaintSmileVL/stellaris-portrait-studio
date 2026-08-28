package org.stellaris.portraitstudio.core.ops;

import java.util.ArrayList;
import java.util.List;

/**
 * Пишет portrait_group для слота.
 * <p>
 * Списки группы сливаются с ванильными: {@code add} дописывает свои имена к уже добавленным,
 * {@code set} сначала очищает список. Поэтому первые имена — ровно столько, сколько ванильных
 * портретов стоит в слоте, — отдаются через set, вытесняя ваниль, а остальные дописываются add.
 * Одним большим set список тоже собирается, но тогда всё держится на том, что движок примет
 * список длиннее ванильного.
 */
public final class GroupWriter {
    /** Контексты, в которых игра спрашивает портрет. */
    public static final List<String> CONTEXTS = List.of("game_setup", "species", "pop", "leader", "ruler");

    private GroupWriter() {
    }

    /**
     * @param vanillaCount сколько портретов показывает ванильный слот: столько же имён уйдёт в set
     */
    public static void group(StringBuilder text, String slot, List<String> portraits, int vanillaCount) {
        group(text, slot, portraits, vanillaCount, "");
    }

    /** @param comment примечание после открывающей скобки — обычно папка, из которой взяты портреты */
    public static void group(StringBuilder text, String slot, List<String> portraits,
                             int vanillaCount, String comment) {
        group(text, slot, portraits, vanillaCount, comment, null);
    }

    /**
     * @param main портрет, который слот показывает по умолчанию; null — первый из списка.
     *             Обложки набора в игре нет, и это один из двух рычагов, которые её заменяют:
     *             именно default открывается в конструкторе империи.
     */
    public static void group(StringBuilder text, String slot, List<String> portraits,
                             int vanillaCount, String comment, String main) {
        text.append("\t").append(slot).append(" = {").append(comment.isEmpty() ? "" : "\t\t# " + comment)
                .append("\n");
        text.append("\t\tdefault = ")
                .append(main != null && portraits.contains(main) ? main : portraits.get(0))
                .append("\n");
        for (String context : CONTEXTS) {
            text.append("\t\t").append(context).append(" = {").append("\n");
            for (String line : lines(portraits, vanillaCount)) {
                text.append("\t\t\t").append(line).append("\n");
            }
            text.append("\t\t}\n");
        }
        text.append("\t}\n");
    }

    /** set на ванильную длину, add — на всё, что сверх неё. */
    public static List<String> lines(List<String> portraits, int vanillaCount) {
        int replaced = Math.max(1, Math.min(vanillaCount, portraits.size()));
        List<String> lines = new ArrayList<>();
        lines.add("set = { portraits = { " + String.join(" ", portraits.subList(0, replaced)) + " } }");
        if (replaced < portraits.size()) {
            lines.add("add = { portraits = { "
                    + String.join(" ", portraits.subList(replaced, portraits.size())) + " } }");
        }
        return lines;
    }
}
