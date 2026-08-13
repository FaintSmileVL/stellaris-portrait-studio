package org.stellaris.portraitstudio.core.ops;

import java.util.ArrayList;
import java.util.List;

/**
 * Подготовленные, но ещё не применённые изменения. Операции ядра ничего не пишут сами: сначала
 * пользователь видит, что именно поменяется, и только потом подтверждает.
 */
public class ChangeSet {
    private final String title;
    private final List<Change> changes = new ArrayList<>();
    private final List<String> notes = new ArrayList<>();

    public ChangeSet(String title) {
        this.title = title;
    }

    public String title() {
        return title;
    }

    public List<Change> changes() {
        return changes;
    }

    /** Пояснения к плану: что и почему получилось именно так. */
    public List<String> notes() {
        return notes;
    }

    public ChangeSet add(Change change) {
        changes.add(change);
        return this;
    }

    public ChangeSet note(String note) {
        notes.add(note);
        return this;
    }

    public boolean isEmpty() {
        return changes.isEmpty();
    }
}
