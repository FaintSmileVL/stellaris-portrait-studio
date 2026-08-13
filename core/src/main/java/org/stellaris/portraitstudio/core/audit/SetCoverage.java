package org.stellaris.portraitstudio.core.audit;

import java.util.ArrayList;
import java.util.List;

/** Насколько мод закрыл слоты одного набора портретов. */
public class SetCoverage {
    private final String set;
    private final String speciesClass;
    private final int total;
    private final List<String> missing = new ArrayList<>();

    public SetCoverage(String set, String speciesClass, int total) {
        this.set = set;
        this.speciesClass = speciesClass;
        this.total = total;
    }

    public String set() {
        return set;
    }

    public String speciesClass() {
        return speciesClass;
    }

    public int total() {
        return total;
    }

    public int covered() {
        return total - missing.size();
    }

    /** Слоты, которые остались ванильными. */
    public List<String> missing() {
        return missing;
    }

    public boolean complete() {
        return missing.isEmpty();
    }
}
