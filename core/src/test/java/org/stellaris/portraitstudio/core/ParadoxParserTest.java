package org.stellaris.portraitstudio.core;

import org.junit.jupiter.api.Test;
import org.stellaris.portraitstudio.core.paradox.ParadoxNode;
import org.stellaris.portraitstudio.core.paradox.ParadoxParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ParadoxParserTest {
    @Test
    void readsNestedBlocksAndComments() throws IOException {
        ParadoxNode root = ParadoxParser.parse(Fixtures.game().resolve("gfx/portraits/portraits/01_mammalian.txt"));

        ParadoxNode portraits = root.firstByKey("portraits");
        assertNotNull(portraits);
        assertEquals(4, portraits.children().size());
        assertEquals("portrait_mammalian_01_entity", portraits.firstByKey("mam1").valueOf("entity"));

        ParadoxNode groups = root.firstByKey("portrait_groups");
        ParadoxNode mam4 = groups.firstByKey("mam4");
        assertEquals("mam4_f", mam4.valueOf("default"));
        // комментарий со скобкой внутри не должен ломать вложенность
        assertNotNull(mam4.firstByKey("game_setup"));
        assertNotNull(mam4.firstByKey("species"));
    }

    @Test
    void keepsQuotedValuesSeparateFromBareWords() throws IOException {
        ParadoxNode root = ParadoxParser.parse(Fixtures.game().resolve("common/portrait_sets/00_sets.txt"));
        ParadoxNode set = root.firstByKey("mammalians");

        assertEquals("MAM", set.valueOf("species_class"));
        ParadoxNode list = set.firstByKey("portraits");
        assertEquals(2, list.children().size());
        assertTrue(list.children().get(0).quoted());
    }

    @Test
    void survivesOptionalOperatorsAndBom(@org.junit.jupiter.api.io.TempDir Path temp) throws IOException {
        // в триггерах игры встречается "owner? = {", а часть файлов идёт с BOM
        Path file = temp.resolve("weird.txt");
        Files.write(file, ("﻿block = {\n\tcapital_scope.ship? = { is_civilian_arkship = yes }\n"
                + "\tcount > 3\n\tname = \"with spaces\"\n}\n").getBytes(StandardCharsets.UTF_8));

        ParadoxNode root = ParadoxParser.parse(file);
        ParadoxNode block = root.firstByKey("block");

        assertNotNull(block);
        assertEquals("with spaces", block.valueOf("name"));
        assertNotNull(block.firstByKey("capital_scope.ship"));
    }
}
