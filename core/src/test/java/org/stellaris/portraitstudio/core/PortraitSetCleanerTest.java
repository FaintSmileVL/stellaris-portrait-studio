package org.stellaris.portraitstudio.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.stellaris.portraitstudio.core.img.Images;
import org.stellaris.portraitstudio.core.ops.Change;
import org.stellaris.portraitstudio.core.ops.ChangeSet;
import org.stellaris.portraitstudio.core.ops.PortraitSetCleaner;
import org.stellaris.portraitstudio.core.paradox.ParadoxNode;
import org.stellaris.portraitstudio.core.paradox.ParadoxParser;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Очистка снимает сделанное. Проверяется здесь не наличие строк, а то, что получилось после
 * разбора: имя, вырезанное не из того места, выглядит в файле почти так же, а игрой читается иначе.
 */
class PortraitSetCleanerTest {
    @TempDir
    Path mod;

    @Test
    void сноситЗакрытыйСлотЦеликомВместеСФайломИКартинками() throws IOException {
        rules("zz_sps_fun13.txt", "# Сгенерировано Stellaris Portrait Studio.\n"
                + "portraits = {\n"
                + declaration("fun13_00") + declaration("fun13_01")
                + "}\n"
                + "portrait_groups = {\n"
                + "\tfun13 = {\n"
                + "\t\tdefault = fun13_00\n"
                + "\t\tspecies = { set = { portraits = { fun13_00 fun13_01 } } }\n"
                + "\t}\n"
                + "}\n");
        pictures("fun13", "fun13_00", "fun13_01");

        ChangeSet plan = clean(List.of("fun13"), List.of());

        // от слота не должно остаться ничего: ни правил, ни картинок — он снова ванильный
        assertEquals(List.of("gfx/models/portraits/fun13/fun13_00.png",
                        "gfx/models/portraits/fun13/fun13_01.png",
                        "gfx/portraits/portraits/zz_sps_fun13.txt"),
                deleted(plan));
        assertTrue(ofKind(plan, Change.Kind.WRITE_TEXT).isEmpty(), "переписывать нечего");
    }

    /** Файл, где рядом лежит чужая работа, остаётся на диске: уходит только цель. */
    @Test
    void вОбщемФайлеУбираетТолькоСвоюГруппуИОбъявления() throws IOException {
        rules("90_handmade.txt", "# написано руками\n"
                + "portraits = {\n"
                + declaration("fun13_00") + declaration("fun9_00")
                + "}\n"
                + "portrait_groups = {\n"
                + "\tfun13 = {\n\t\tdefault = fun13_00\n"
                + "\t\tspecies = { set = { portraits = { fun13_00 } } }\n\t}\n"
                + "\tfun9 = {\n\t\tdefault = fun9_00\n"
                + "\t\tspecies = { set = { portraits = { fun9_00 } } }\n\t}\n"
                + "}\n");
        pictures("fun13", "fun13_00");
        pictures("fun9", "fun9_00");

        ChangeSet plan = clean(List.of("fun13"), List.of());

        ParadoxNode file = ParadoxParser.parseText(textOf(plan, "90_handmade.txt"));
        ParadoxNode groups = file.firstByKey("portrait_groups");
        assertNull(groups.firstByKey("fun13"), "группа снятого слота ушла");
        assertNotNull(groups.firstByKey("fun9"), "чужая группа осталась");
        assertNull(file.firstByKey("portraits").firstByKey("fun13_00"), "объявление ушло");
        assertNotNull(file.firstByKey("portraits").firstByKey("fun9_00"), "чужое объявление осталось");
        assertEquals(List.of("gfx/models/portraits/fun13/fun13_00.png"), deleted(plan));
    }

    @Test
    void сниматьОтдельныеПортретыМожноИПрежниеОстаютсяНаМестах() throws IOException {
        rules("zz_sps_fun13.txt", "portraits = {\n"
                + declaration("fun13_00") + declaration("fun13_01") + declaration("fun13_02")
                + "}\n"
                + "portrait_groups = {\n"
                + "\tfun13 = {\n\t\tdefault = fun13_00\n"
                + "\t\tspecies = { set = { portraits = { fun13_00 fun13_01 fun13_02 } } }\n"
                + "\t\tpop = { set = { portraits = { fun13_00 fun13_01 fun13_02 } } }\n\t}\n"
                + "}\n");
        pictures("fun13", "fun13_00", "fun13_01", "fun13_02");

        ChangeSet plan = clean(List.of("fun13"), List.of("fun13_01"));

        ParadoxNode file = ParadoxParser.parseText(textOf(plan, "zz_sps_fun13.txt"));
        ParadoxNode group = file.firstByKey("portrait_groups").firstByKey("fun13");
        assertEquals(List.of("fun13_00", "fun13_02"), listed(group, "species"));
        assertEquals(List.of("fun13_00", "fun13_02"), listed(group, "pop"));
        assertEquals("fun13_00", group.valueOf("default"), "главный не менялся");
        assertNull(file.firstByKey("portraits").firstByKey("fun13_01"));
        assertNotNull(file.firstByKey("portraits").firstByKey("fun13_02"), "прежние имена на местах");
        assertEquals(List.of("gfx/models/portraits/fun13/fun13_01.png"), deleted(plan));
    }

    /** Снятый главный портрет уводит за собой и default: иначе конструктор откроется на пустоте. */
    @Test
    void главныйПортретПереезжаетНаОставшийся() throws IOException {
        rules("zz_sps_fun13.txt", "portraits = {\n"
                + declaration("fun13_00") + declaration("fun13_01")
                + "}\n"
                + "portrait_groups = {\n"
                + "\tfun13 = {\n\t\tdefault = fun13_00\n"
                + "\t\tspecies = { set = { portraits = { fun13_00 fun13_01 } } }\n\t}\n"
                + "}\n");
        pictures("fun13", "fun13_00", "fun13_01");

        ChangeSet plan = clean(List.of("fun13"), List.of("fun13_00"));

        ParadoxNode group = ParadoxParser.parseText(textOf(plan, "zz_sps_fun13.txt"))
                .firstByKey("portrait_groups").firstByKey("fun13");
        assertEquals("fun13_01", group.valueOf("default"));
        assertEquals(List.of("fun13_01"), listed(group, "species"));
    }

    /** Одно имя нередко стоит в двух слотах: снимая один, второй ломать нельзя. */
    @Test
    void неУдаляетПортретНаКоторыйСсылаетсяДругойСлот() throws IOException {
        rules("zz_sps_shared.txt", "portraits = {\n"
                + declaration("shared_00")
                + "}\n"
                + "portrait_groups = {\n"
                + "\tfun13 = {\n\t\tdefault = shared_00\n"
                + "\t\tspecies = { set = { portraits = { shared_00 } } }\n\t}\n"
                + "\tfun9 = {\n\t\tdefault = shared_00\n"
                + "\t\tspecies = { set = { portraits = { shared_00 } } }\n\t}\n"
                + "}\n");
        pictures("shared", "shared_00");

        ChangeSet plan = clean(List.of("fun13"), List.of());

        ParadoxNode file = ParadoxParser.parseText(textOf(plan, "zz_sps_shared.txt"));
        assertNull(file.firstByKey("portrait_groups").firstByKey("fun13"));
        assertNotNull(file.firstByKey("portraits").firstByKey("shared_00"),
                "объявление нужно оставшемуся слоту");
        assertTrue(deleted(plan).isEmpty(), "картинка ещё используется: " + deleted(plan));
    }

    @Test
    void сноситСвойНаборВместеСКатегориейИНазванием() throws IOException {
        rules("zz_sps_neko.txt", "portraits = {\n"
                + declaration("neko_00") + declaration("neko_01")
                + "}\n");
        write("common/portrait_sets/zz_sps_neko.txt",
                "neko = {\n\tspecies_class = MAM\n\n"
                        + "\tportraits = {\n\t\t\"neko_00\"\n\t\t\"neko_01\"\n\t}\n}\n");
        write("common/portrait_categories/zz_sps_neko.txt",
                "neko_category = {\n\tname = zz_sps_neko\n\n\tsets = {\n\t\tneko\n\t}\n}\n");
        write("localisation/english/zz_sps_neko_l_english.yml",
                "﻿l_english:\n zz_sps_neko:0 \"Neko\"\n");
        pictures("neko", "neko_00", "neko_01");

        ChangeSet plan = clean(List.of("neko"), List.of());

        assertEquals(List.of("common/portrait_categories/zz_sps_neko.txt",
                        "common/portrait_sets/zz_sps_neko.txt",
                        "gfx/models/portraits/neko/neko_00.png",
                        "gfx/models/portraits/neko/neko_01.png",
                        "gfx/portraits/portraits/zz_sps_neko.txt",
                        "localisation/english/zz_sps_neko_l_english.yml"),
                deleted(plan));
    }

    /** Название набора убирается построчно: в чужом файле локализации соседние строки не наши. */
    @Test
    void изОбщегоФайлаЛокализацииУбираетТолькоСвоюСтроку() throws IOException {
        rules("zz_sps_neko.txt", "portraits = {\n" + declaration("neko_00") + "}\n");
        write("common/portrait_sets/zz_sps_neko.txt",
                "neko = {\n\tspecies_class = MAM\n\tportraits = {\n\t\t\"neko_00\"\n\t}\n}\n");
        write("common/portrait_categories/zz_sps_neko.txt",
                "neko_category = {\n\tname = zz_sps_neko\n\tsets = {\n\t\tneko\n\t}\n}\n");
        write("localisation/english/mod_l_english.yml",
                "﻿l_english:\n zz_sps_neko:0 \"Neko\"\n other_key:0 \"Something else\"\n");
        pictures("neko", "neko_00");

        ChangeSet plan = clean(List.of("neko"), List.of());

        String localisation = textOf(plan, "mod_l_english.yml");
        assertFalse(localisation.contains("zz_sps_neko:0"), localisation);
        assertTrue(localisation.contains("other_key:0 \"Something else\""), localisation);
    }

    @Test
    void проСлотКоторыйМодНеЗакрывалГоворитПрямо() throws IOException {
        rules("zz_sps_fun13.txt", "portraits = {\n" + declaration("fun13_00") + "}\n");

        ChangeSet plan = clean(List.of("mam9"), List.of());

        assertTrue(plan.isEmpty(), "плану нечего делать");
        assertTrue(plan.notes().stream().anyMatch(note -> note.contains("mam9")), plan.notes().toString());
    }

    private ChangeSet clean(List<String> targets, List<String> only) throws IOException {
        return new PortraitSetCleaner(mod).plan(targets, only);
    }

    private static String declaration(String name) {
        String folder = name.substring(0, name.lastIndexOf('_'));
        return "\t" + name + " = { texturefile = \"gfx/models/portraits/" + folder + "/" + name
                + ".png\" }\n";
    }

    private void rules(String name, String text) throws IOException {
        write(PortraitScanner.PORTRAITS_DIR + "/" + name, text);
    }

    private void write(String relative, String text) throws IOException {
        Path file = mod.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    private void pictures(String folder, String... names) throws IOException {
        for (String name : names) {
            Images.writePng(new BufferedImage(10, 20, BufferedImage.TYPE_INT_ARGB),
                    mod.resolve("gfx/models/portraits/" + folder + "/" + name + ".png"));
        }
    }

    /** Что план удаляет — путями от корня мода и по алфавиту: порядок здесь не важен, состав важен. */
    private List<String> deleted(ChangeSet plan) {
        List<String> paths = new ArrayList<>();
        for (Change change : ofKind(plan, Change.Kind.DELETE)) {
            paths.add(mod.relativize(change.target()).toString().replace('\\', '/'));
        }
        paths.sort(String::compareTo);
        return paths;
    }

    /** Имена, которые группа показывает в одном контексте, — после разбора, а не по подстроке. */
    private static List<String> listed(ParadoxNode group, String context) {
        List<String> names = new ArrayList<>();
        collect(group.firstByKey(context), names);
        return names;
    }

    private static void collect(ParadoxNode node, List<String> into) {
        if (node == null) {
            return;
        }
        for (ParadoxNode child : node.children()) {
            if (child.key() == null && child.scalar() != null) {
                into.add(child.scalar());
            }
            collect(child, into);
        }
    }

    private static List<Change> ofKind(ChangeSet plan, Change.Kind kind) {
        return plan.changes().stream().filter(change -> change.kind() == kind)
                .collect(Collectors.toList());
    }

    private static String textOf(ChangeSet plan, String suffix) {
        String wanted = suffix.replace('/', java.io.File.separatorChar);
        return plan.changes().stream()
                .filter(change -> change.kind() == Change.Kind.WRITE_TEXT)
                .filter(change -> change.target().toString().endsWith(wanted))
                .findFirst().orElseThrow(() -> new AssertionError("нет файла " + suffix + " в плане: "
                        + plan.changes().stream().map(change -> change.target().toString())
                        .collect(Collectors.joining(", "))))
                .text();
    }
}
