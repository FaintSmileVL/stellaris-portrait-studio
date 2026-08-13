package org.stellaris.portraitstudio.core;

import org.junit.jupiter.api.Test;
import org.stellaris.portraitstudio.core.ops.Change;
import org.stellaris.portraitstudio.core.ops.ChangeSet;
import org.stellaris.portraitstudio.core.ops.OverrideGenerator;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Ванильный портрет, заданный моделью, картинкой не подменить: движок рисует модель. Генератор
 * объявляет картинку под алиасом и вешает на ванильное имя группу — только она перебивает модель.
 */
class OverrideGeneratorTest {
    @Test
    void wrapsTextureAddedOverVanillaModelIntoGroup() throws IOException {
        String text = text(plan());

        assertTrue(text.contains("mam9_sps = { texturefile = \"gfx/models/portraits/anime/anime_00.png\""));
        assertTrue(text.contains("\tmam9 = {"));
        assertTrue(text.contains("default = mam9_sps"));
        assertTrue(text.contains("game_setup = { set = { portraits = { mam9_sps } } }"));
    }

    @Test
    void coversNamesThatPrescriptedEmpiresCallDirectly() throws IOException {
        // слот mam4 мод перехватил, но империи зовут mam4_f и mam4_m по имени, мимо слота
        String text = text(plan());

        assertTrue(text.contains("mam4_f_sps = { texturefile ="));
        assertTrue(text.contains("mam4_m_sps = { texturefile ="));
        assertTrue(text.contains("\tmam4_f = {"));
        assertTrue(text.contains("\tmam4_m = {"));
    }

    @Test
    void countsWhatItFound() throws IOException {
        ChangeSet plan = plan();

        assertEquals("Всего имён: 3, из них дописанных текстурой: 1", plan.notes().get(0));
    }

    @Test
    void writesToPrefixedFileInsidePortraitsFolder() throws IOException {
        Change change = plan().changes().get(0);

        assertEquals(Fixtures.mod().resolve(PortraitScanner.PORTRAITS_DIR)
                .resolve("zz_sps_vanilla_overrides.txt"), change.target());
    }

    private static ChangeSet plan() throws IOException {
        return new OverrideGenerator(Fixtures.game(), Fixtures.mod(), "zz_sps_").plan();
    }

    private static String text(ChangeSet plan) {
        assertEquals(1, plan.changes().size());
        return plan.changes().get(0).text();
    }
}
