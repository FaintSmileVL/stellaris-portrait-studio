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

    /** Вырезание — обратная сторона той же осторожности: уходит блок, соседи остаются как были. */
    @Test
    void вырезаетБлокЦеликомНеТрогаяСоседей() {
        String text = "portrait_groups = {\n"
                + "\tfun13 = {\n"
                + "\t\tdefault = fun13_00\n"
                + "\t\tspecies = { set = { portraits = { fun13_00 } } }\n"
                + "\t}\n"
                + "\tfun9 = {\n\t\tdefault = fun9_00\n\t}\n"
                + "}\n";

        String updated = ParadoxEdit.removeBlock(text, List.of("portrait_groups"), "fun13");

        assertEquals("portrait_groups = {\n"
                + "\tfun9 = {\n\t\tdefault = fun9_00\n\t}\n"
                + "}\n", updated);
    }

    @Test
    void вырезаетНаборВерхнегоУровняИЧужойОстаётся() {
        String text = "# два набора в одном файле\n"
                + "neko = {\n\tspecies_class = MAM\n\tportraits = {\n\t\t\"neko_00\"\n\t}\n}\n"
                + "fungi = {\n\tspecies_class = FUN\n}\n";

        String updated = ParadoxEdit.removeBlock(text, List.of(), "neko");

        assertEquals("# два набора в одном файле\n"
                + "fungi = {\n\tspecies_class = FUN\n}\n", updated);
    }

    @Test
    void убираетИменаИзСписковНоНеТрогаетКлючиИЗначения() {
        String text = "portrait_groups = {\n"
                + "\tfun13 = {\n"
                + "\t\tdefault = fun13_00\n"
                + "\t\tspecies = { set = { portraits = { fun13_00 fun13_01 fun13_02 } } }\n"
                + "\t\tpop = {\n\t\t\tset = { portraits = {\n\t\t\t\tfun13_01\n\t\t\t} }\n\t\t}\n"
                + "\t}\n"
                + "}\n";

        String updated = ParadoxEdit.removeNames(text, List.of("portrait_groups", "fun13"),
                List.of("fun13_01"));

        // имя ушло из обоих списков, а «default = fun13_00» и одиночный пробел не пострадали
        assertTrue(updated.contains("portraits = { fun13_00 fun13_02 } }"), updated);
        assertTrue(updated.contains("pop = {\n\t\t\tset = { portraits = {\n\t\t\t} }\n\t\t}"), updated);
        assertTrue(updated.contains("default = fun13_00"), updated);
    }

    /** Имя, стоящее ключом объявления, — не элемент списка: снимать его надо целым блоком. */
    @Test
    void неПутаетИмяВСпискеСИменемОбъявления() {
        String text = "portraits = {\n"
                + "\tfun13_00 = { texturefile = \"gfx/models/portraits/fun13/fun13_00.png\" }\n"
                + "}\n";

        assertEquals(text, ParadoxEdit.removeNames(text, List.of("portraits"), List.of("fun13_00")));
    }

    @Test
    void молчаНеРежетТогоЧегоНет() {
        assertNull(ParadoxEdit.removeBlock("portrait_groups = {\n\tfun9 = {\n\t}\n}\n",
                List.of("portrait_groups"), "fun13"));
        assertNull(ParadoxEdit.removeNames("neko = {\n}\n", List.of("fungi"), List.of("x")));
    }
}
