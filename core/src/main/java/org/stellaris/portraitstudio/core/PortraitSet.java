package org.stellaris.portraitstudio.core;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Набор портретов из {@code common/portrait_sets}: связывает класс вида со списком имён-слотов.
 * <p>
 * Слот резолвится либо в портрет, либо в одноимённую portrait_group — на этом и держится замена
 * ванильных портретов модами.
 */
public class PortraitSet {
    private final String name;
    private final String speciesClass;
    private final Set<String> slots = new LinkedHashSet<>();

    public PortraitSet(String name, String speciesClass) {
        this.name = name;
        this.speciesClass = speciesClass;
    }

    public String name() {
        return name;
    }

    public String speciesClass() {
        return speciesClass == null ? "?" : speciesClass;
    }

    public Set<String> slots() {
        return slots;
    }

    @Override
    public String toString() {
        return name + " (" + speciesClass() + "): " + slots.size() + " slots";
    }
}
