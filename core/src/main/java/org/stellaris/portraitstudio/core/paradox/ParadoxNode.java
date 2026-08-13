package org.stellaris.portraitstudio.core.paradox;

import java.util.ArrayList;
import java.util.List;

/**
 * @author : faint
 * @date : 13.08.2026
 * Узел скриптового формата Paradox: либо {@code ключ = значение}, либо {@code ключ = { ... }},
 * либо одиночный элемент списка (тогда ключ пустой).
 */
public class ParadoxNode {
    private final String key;
    private final String scalar;
    private final boolean quoted;
    private final List<ParadoxNode> children = new ArrayList<>();

    public ParadoxNode(String key, String scalar, boolean quoted) {
        this.key = key;
        this.scalar = scalar;
        this.quoted = quoted;
    }

    public static ParadoxNode block(String key) {
        return new ParadoxNode(key, null, false);
    }

    public String key() {
        return key;
    }

    public String scalar() {
        return scalar;
    }

    /** Значение было в кавычках — в базах игры так записаны имена портретов. */
    public boolean quoted() {
        return quoted;
    }

    public boolean isBlock() {
        return scalar == null;
    }

    public List<ParadoxNode> children() {
        return children;
    }

    public void add(ParadoxNode child) {
        children.add(child);
    }

    /** Блоки и значения с указанным ключом на один уровень вниз. */
    public List<ParadoxNode> childrenByKey(String wantedKey) {
        List<ParadoxNode> found = new ArrayList<>();
        for (ParadoxNode child : children) {
            if (wantedKey.equals(child.key)) {
                found.add(child);
            }
        }
        return found;
    }

    public ParadoxNode firstByKey(String wantedKey) {
        for (ParadoxNode child : children) {
            if (wantedKey.equals(child.key)) {
                return child;
            }
        }
        return null;
    }

    /** Значение простого поля вида {@code species_class = MAM}. */
    public String valueOf(String wantedKey) {
        ParadoxNode child = firstByKey(wantedKey);
        return child == null ? null : child.scalar;
    }

    /** Все закавыченные значения внутри поддерева — так собираются списки портретов. */
    public void collectQuoted(List<String> into) {
        if (quoted && scalar != null) {
            into.add(scalar);
        }
        for (ParadoxNode child : children) {
            child.collectQuoted(into);
        }
    }

    @Override
    public String toString() {
        return isBlock() ? key + " = { " + children.size() + " }" : key + " = " + scalar;
    }
}
