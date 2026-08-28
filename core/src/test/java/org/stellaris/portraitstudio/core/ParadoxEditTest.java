package org.stellaris.portraitstudio.core;

import org.junit.jupiter.api.Test;
import org.stellaris.portraitstudio.core.paradox.ParadoxEdit;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Правка чужого файла: дописать строку в блок и не тронуть больше ничего. */
class ParadoxEditTest {
    @Test
    void дописываетВКонецБлокаСохраняяОстальное() {
        String text = "# мои кошколюди\n"
                + "neko = {\n"
                + "\tspecies_class = MAM\n"
                + "\tportraits = {\n"
                + "\t\t\"neko_00\"\n"
                + "\t}\n"
                + "}\n";

        String updated = ParadoxEdit.appendToBlock(text, List.of("neko", "portraits"),
                List.of("\"neko_01\""));

        assertEquals("# мои кошколюди\n"
                + "neko = {\n"
                + "\tspecies_class = MAM\n"
                + "\tportraits = {\n"
                + "\t\t\"neko_00\"\n"
                + "\t\t\"neko_01\"\n"
                + "\t}\n"
                + "}\n", updated);
    }

    @Test
    void неПутаетОдноимённыеБлокиРазныхНаборов() {
        String text = "a = {\n\tportraits = {\n\t\t\"a_00\"\n\t}\n}\n"
                + "b = {\n\tportraits = {\n\t\t\"b_00\"\n\t}\n}\n";

        String updated = ParadoxEdit.appendToBlock(text, List.of("b", "portraits"), List.of("\"b_01\""));

        assertTrue(updated.contains("\t\t\"b_00\"\n\t\t\"b_01\"\n"), updated);
        assertTrue(updated.contains("a = {\n\tportraits = {\n\t\t\"a_00\"\n\t}\n}"), updated);
    }

    /** Скобка внутри комментария не должна сбивать счёт вложенности. */
    @Test
    void невидитСкобокВКомментарияхИКавычках() {
        String text = "neko = {\n"
                + "\t# было бы } тут — блок бы кончился\n"
                + "\tname = \"} не скобка\"\n"
                + "\tportraits = {\n\t\t\"neko_00\"\n\t}\n"
                + "}\n";

        String updated = ParadoxEdit.appendToBlock(text, List.of("neko", "portraits"),
                List.of("\"neko_01\""));

        assertTrue(updated.contains("\"neko_00\"\n\t\t\"neko_01\""), updated);
    }

    @Test
    void молчаНеПишетТудаГдеБлокаНет() {
        assertNull(ParadoxEdit.appendToBlock("neko = {\n\tspecies_class = MAM\n}\n",
                List.of("neko", "portraits"), List.of("\"neko_01\"")));
        assertNull(ParadoxEdit.appendToBlock("neko = {\n}\n",
                List.of("fungi", "portraits"), List.of("\"x\"")));
    }
}
