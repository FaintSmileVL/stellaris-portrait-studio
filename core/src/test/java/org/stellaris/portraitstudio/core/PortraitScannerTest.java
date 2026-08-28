package org.stellaris.portraitstudio.core;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PortraitScannerTest {
    /**
     * Пре-космический набор не должен приносить с собой портреты основного. В игре у
     * {@code pre_fungoids} собственных портретов два, а в {@code uplifted_portraits} стоят
     * {@code fun9} и {@code fun13} из {@code fungoids} — вид получит их после возвышения. Пока они
     * считались слотами, набор выглядел вдвое больше, и мододел закрывал чужие слоты, затирая
     * основной набор своими картинками.
     */
    @Test
    void преКосмическийНаборНеБерётСлотыОсновного() throws IOException {
        List<PortraitSet> sets = PortraitScanner.readPortraitSets(Fixtures.game());

        PortraitSet pre = sets.stream().filter(set -> set.name().equals("pre_mammalians"))
                .findFirst().orElse(null);
        assertNotNull(pre, "пре-космический набор прочитан");
        assertEquals(List.of("pre_mam1", "pre_mam4"), List.copyOf(pre.slots()));
        assertFalse(pre.slots().contains("mam1"), "портрет возвышения — слот основного набора");
        assertFalse(pre.slots().contains("mam4"));
    }

    /** Условные портреты — полноценные слоты: их видно в конструкторе при подходящем DLC. */
    @Test
    void условныеПортретыОстаютсяСлотами() throws IOException {
        List<PortraitSet> sets = PortraitScanner.readPortraitSets(Fixtures.game());

        PortraitSet main = sets.stream().filter(set -> set.name().equals("mammalians"))
                .findFirst().orElse(null);
        assertNotNull(main);
        assertTrue(main.slots().contains("mam9"), "портрет из conditional_portraits — слот набора");
        assertEquals(3, main.slots().size());
    }
}
