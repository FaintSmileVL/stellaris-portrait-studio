package org.stellaris.portraitstudio.core;

import org.junit.jupiter.api.Test;
import org.stellaris.portraitstudio.core.ops.ChangeSet;
import org.stellaris.portraitstudio.core.ops.SlotDistributor;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Раздача расставляет портреты мода по слотам набора. У фикстуры картинок меньше, чем слотов,
 * — ровно тот случай, когда раздавать нечего и об этом надо сказать, а не молчать.
 */
class SlotDistributorTest {
    @Test
    void fillsSlotsWithWhatTheModHas() throws IOException {
        String text = onlyText(plan(List.of()));

        assertTrue(text.contains("\tmam1 = {"));
        assertTrue(text.contains("\tmam4 = {"));
        // ванильный mam1 показывает один портрет — его и вытесняем через set
        assertTrue(text.contains("set = { portraits = { anime_00 } }"), text);
        assertTrue(text.contains("set = { portraits = { anime_01 } }"), text);
        // куску из одного портрета дописывать нечего
        assertFalse(text.contains("add = {"), text);
    }

    @Test
    void neverShowsOneImageInTwoSlots() throws IOException {
        String text = onlyText(plan(List.of()));

        // mam9 объявлен той же картинкой, что и anime_00: копия не должна попасть в раздачу
        assertFalse(text.contains("portraits = { mam9 }"));
        // какой слот какой кусок получит — не задано, но портрет достаётся ровно одному из них
        String mam1 = blockOf(text, "mam1");
        String mam4 = blockOf(text, "mam4");
        assertNotEquals(mam1.contains("anime_00"), mam4.contains("anime_00"));
        assertNotEquals(mam1.contains("anime_01"), mam4.contains("anime_01"));
    }

    @Test
    void saysWhenPortraitsRunOut() throws IOException {
        ChangeSet plan = plan(List.of());

        assertTrue(plan.notes().stream().anyMatch(note -> note.contains("mam9")),
                "слот, которому не хватило портретов, должен быть назван: " + plan.notes());
    }

    @Test
    void touchesOnlyRequestedSlots() throws IOException {
        String text = onlyText(plan(List.of("mam1")));

        assertTrue(text.contains("\tmam1 = {"));
        assertFalse(text.contains("\tmam4 = {"));
    }

    @Test
    void reportsUnknownSet() {
        IOException failure = assertThrows(IOException.class, () -> plan(List.of("mam1"), "molluscoids"));

        assertTrue(failure.getMessage().contains("molluscoids"));
    }

    @Test
    void changesNothingWhenNoRequestedSlotBelongsToTheSet() throws IOException {
        ChangeSet plan = plan(List.of("art7"));

        assertTrue(plan.isEmpty());
    }

    private static ChangeSet plan(List<String> slots) throws IOException {
        return plan(slots, "mammalians");
    }

    private static ChangeSet plan(List<String> slots, String set) throws IOException {
        return new SlotDistributor(Fixtures.game(), Fixtures.mod(), "zz_sps_").plan(set, slots);
    }

    private static String onlyText(ChangeSet plan) {
        assertEquals(1, plan.changes().size());
        return plan.changes().get(0).text();
    }

    /** Кусок сгенерированного файла от «слот = {» до закрывающей скобки этого слота. */
    private static String blockOf(String text, String slot) {
        int from = text.indexOf("\t" + slot + " = {");
        assertTrue(from >= 0, "в раздаче нет слота " + slot);
        int to = text.indexOf("\n\t}", from);
        return text.substring(from, to < 0 ? text.length() : to);
    }
}
