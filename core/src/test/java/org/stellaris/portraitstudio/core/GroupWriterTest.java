package org.stellaris.portraitstudio.core;

import org.junit.jupiter.api.Test;
import org.stellaris.portraitstudio.core.ops.GroupWriter;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Списки группы сливаются с ванильными: set очищает список, add дописывает. Сколько имён уходит
 * в set — не мелочь оформления: от этого зависит, станет ли выбор длиннее ванильного.
 */
class GroupWriterTest {
    @Test
    void replacesAsManyNamesAsVanillaShowsAndAddsTheRest() {
        List<String> lines = GroupWriter.lines(List.of("a", "b", "c", "d"), 2);

        assertEquals(List.of(
                "set = { portraits = { a b } }",
                "add = { portraits = { c d } }"), lines);
    }

    @Test
    void writesOneLineWhenThereIsNothingToAdd() {
        assertEquals(List.of("set = { portraits = { a b } }"),
                GroupWriter.lines(List.of("a", "b"), 2));
        assertEquals(List.of("set = { portraits = { a } }"),
                GroupWriter.lines(List.of("a"), 5));
    }

    @Test
    void alwaysReplacesAtLeastOne() {
        // слот без ванильных портретов всё равно должен начинаться с set, иначе ваниль останется
        assertEquals(List.of(
                "set = { portraits = { a } }",
                "add = { portraits = { b } }"), GroupWriter.lines(List.of("a", "b"), 0));
    }
}
