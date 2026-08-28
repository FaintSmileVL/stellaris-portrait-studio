package org.stellaris.portraitstudio.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.stellaris.portraitstudio.core.img.Images;
import org.stellaris.portraitstudio.core.ops.Applier;
import org.stellaris.portraitstudio.core.ops.Change;
import org.stellaris.portraitstudio.core.ops.ChangeSet;
import org.stellaris.portraitstudio.core.ops.PortraitSetAppender;
import org.stellaris.portraitstudio.core.paradox.ParadoxNode;
import org.stellaris.portraitstudio.core.paradox.ParadoxParser;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Дополнение добавляет к тому, что в моде уже есть. Главное, что здесь проверяется, — прежняя
 * работа мододела остаётся нетронутой: имена, нумерация и файлы, написанные руками.
 */
class PortraitSetAppenderTest {
    @TempDir
    Path mod;
    @TempDir
    Path source;

    @Test
    void дописываетВГруппуЗакрытогоСлотаНеТрогаяПрежнихИмён() throws IOException {
        rules("90_anime.txt", "portraits = {\n"
                + "\tanime_00 = { texturefile = \"gfx/models/portraits/anime/anime_00.png\" }\n"
                + "\tanime_01 = { texturefile = \"gfx/models/portraits/anime/anime_01.png\" }\n"
                + "}\n"
                + "portrait_groups = {\n"
                + "\tmam9 = {\n"
                + "\t\tdefault = anime_00\n"
                + "\t\tspecies = { set = { portraits = { anime_00 anime_01 } } }\n"
                + "\t}\n"
                + "}\n");
        images("new.png");

        ChangeSet plan = plan("mam9");

        List<Change> pictures = ofKind(plan, Change.Kind.WRITE_IMAGE);
        assertEquals(1, pictures.size(), "картинок ровно столько, сколько добавили");
        // новая ложится рядом с прежними и продолжает их нумерацию
        assertEquals(mod.resolve("gfx/models/portraits/anime/anime_02.png"), pictures.get(0).target());

        String text = textOf(plan, "90_anime.txt");
        assertTrue(text.contains("anime_00 = { texturefile"), text);
        assertTrue(text.contains("anime_01 = { texturefile"), text);
        assertTrue(text.contains("anime_02 = { texturefile = \"gfx/models/portraits/anime/anime_02.png\" }"),
                text);
        // прежний список остался как был, новое имя пришло отдельным add внутри того же контекста
        assertTrue(text.contains("set = { portraits = { anime_00 anime_01 } }"), text);
        assertEquals(List.of("anime_02"), added(text, "mam9", "species"), text);
        assertTrue(text.contains("default = anime_00"), "главный портрет слота не менялся");
    }

    /**
     * Место вставки важнее самой строки: add, поставленный рядом с контекстом, а не внутри него,
     * выглядит в файле почти так же, но игрой не читается. Однажды так и вышло — на живом моде,
     * где контекст записан одной строкой.
     */
    @Test
    void кладётДополнениеВнутрьКонтекстаАНеРядом() throws IOException {
        rules("90_anime.txt", "portraits = {\n"
                + "\tanime_00 = { texturefile = \"gfx/models/portraits/anime/anime_00.png\" }\n"
                + "}\n"
                + "portrait_groups = {\n\tmam9 = {\n\t\tdefault = anime_00\n"
                + "\t\tspecies = { set = { portraits = { anime_00 } } }\n\t}\n}\n");
        images("new.png");

        String text = textOf(plan("mam9"), "90_anime.txt");

        assertEquals(List.of("anime_01"), added(text, "mam9", "species"), text);
        // на уровне самой группы add стоять не должен: там игра списков не читает
        ParadoxNode group = ParadoxParser.parseText(text)
                .firstByKey("portrait_groups").firstByKey("mam9");
        assertEquals(List.of(), group.childrenByKey("add"), text);
    }

    /** Имена из add внутри контекста — так, как их прочитает игра, а не как их видно глазами. */
    private static List<String> added(String text, String slot, String context) {
        ParadoxNode block = ParadoxParser.parseText(text)
                .firstByKey("portrait_groups").firstByKey(slot).firstByKey(context);
        List<String> names = new java.util.ArrayList<>();
        for (ParadoxNode add : block.childrenByKey("add")) {
            for (ParadoxNode entry : add.firstByKey("portraits").children()) {
                if (entry.key() == null && entry.scalar() != null) {
                    names.add(entry.scalar());
                }
            }
        }
        return names;
    }

    /** Дополнение идёт в те контексты, где мод уже задал слот: выдумывать за него остальные нельзя. */
    @Test
    void дописываетВоВсеКонтекстыГдеСлотЗадан() throws IOException {
        rules("90_anime.txt", "portraits = {\n"
                + "\tanime_00 = { texturefile = \"gfx/models/portraits/anime/anime_00.png\" }\n"
                + "}\n"
                + "portrait_groups = {\n"
                + "\tmam9 = {\n"
                + "\t\tdefault = anime_00\n"
                + "\t\tspecies = { set = { portraits = { anime_00 } } }\n"
                + "\t\tpop = { set = { portraits = { anime_00 } } }\n"
                + "\t}\n"
                + "}\n");
        images("new.png");

        String text = textOf(plan("mam9"), "90_anime.txt");

        assertEquals(List.of("anime_01"), added(text, "mam9", "species"), text);
        assertEquals(List.of("anime_01"), added(text, "mam9", "pop"), text);
        assertFalse(text.contains("leader"), "контекст, которого у мода не было, не появляется");
    }

    @Test
    void продолжаетНумерациюСПервогоСвободного() throws IOException {
        StringBuilder declared = new StringBuilder("portraits = {\n");
        StringBuilder listed = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            String name = String.format("anime_%02d", i);
            declared.append("\t").append(name)
                    .append(" = { texturefile = \"gfx/models/portraits/anime/").append(name)
                    .append(".png\" }\n");
            listed.append(name).append(" ");
        }
        declared.append("}\nportrait_groups = {\n\tmam9 = {\n\t\tdefault = anime_00\n"
                + "\t\tspecies = { set = { portraits = { " + listed.toString().trim() + " } } }\n\t}\n}\n");
        rules("90_anime.txt", declared.toString());
        images("a.png", "b.png");

        ChangeSet plan = plan("mam9");

        List<Change> pictures = ofKind(plan, Change.Kind.WRITE_IMAGE);
        assertEquals("anime_10.png", pictures.get(0).target().getFileName().toString());
        assertEquals("anime_11.png", pictures.get(1).target().getFileName().toString());
    }

    /** Своё имя набора — свой файл в common/portrait_sets: туда и дописываются новые портреты. */
    @Test
    void дописываетВСвойНаборМода() throws IOException {
        rules("zz_sps_neko.txt", "portraits = {\n"
                + "\tneko_00 = { texturefile = \"gfx/models/portraits/neko/neko_00.png\" }\n"
                + "\tneko_01 = { texturefile = \"gfx/models/portraits/neko/neko_01.png\" }\n"
                + "}\n");
        write("common/portrait_sets/zz_sps_neko.txt", "# набор кошколюдей\n"
                + "neko = {\n\tspecies_class = MAM\n\n"
                + "\tportraits = {\n\t\t\"neko_00\"\n\t\t\"neko_01\"\n\t}\n}\n");
        images("new.png");

        ChangeSet plan = plan("neko");

        assertEquals(mod.resolve("gfx/models/portraits/neko/neko_02.png"),
                ofKind(plan, Change.Kind.WRITE_IMAGE).get(0).target());
        String set = textOf(plan, "common/portrait_sets/zz_sps_neko.txt");
        assertTrue(set.contains("\"neko_00\""), set);
        assertTrue(set.contains("\"neko_01\""), set);
        assertTrue(set.contains("\"neko_02\""), set);
        assertTrue(set.contains("# набор кошколюдей"), "комментарий мододела не теряется");
        assertTrue(set.contains("species_class = MAM"), set);
        String declared = textOf(plan, "zz_sps_neko.txt");
        assertTrue(declared.contains("neko_02 = { texturefile = \"gfx/models/portraits/neko/neko_02.png\" }"),
                declared);
        assertFalse(declared.contains("portrait_groups"), "свой набор ванильные слоты не трогает");
    }

    @Test
    void неДополняетСлотКоторыйМодНеЗакрывал() throws IOException {
        rules("90_anime.txt", "portraits = {\n"
                + "\tanime_00 = { texturefile = \"gfx/models/portraits/anime/anime_00.png\" }\n}\n");
        images("new.png");

        ChangeSet plan = plan("mam4");

        assertTrue(plan.isEmpty());
        assertTrue(plan.notes().get(0).contains("не закрывал"), plan.notes().toString());
    }

    /** Слот, закрытый подменой texturefile: группы ещё нет, но прежняя картинка должна остаться. */
    @Test
    void заводитГруппуКогдаСлотЗакрытПодменойКартинки() throws IOException {
        rules("90_anime.txt", "portraits = {\n"
                + "\tmam9 = { texturefile = \"gfx/models/portraits/anime/mam9.png\" }\n}\n");
        images("new.png");

        ChangeSet plan = plan("mam9");

        String text = textOf(plan, "zz_sps_mam9.txt");
        assertTrue(text.contains("mam9_00 = { texturefile"), text);
        assertTrue(text.contains("set = { portraits = { mam9 } }"), text);
        assertTrue(text.contains("add = { portraits = { mam9_00 } }"), text);
    }

    /**
     * Самая дорогая проверка: план применяется по-настоящему, и мод читается заново. Именно здесь
     * видно, что дополнение не потеряло ни одного прежнего имени — на файлах, а не на строках плана.
     */
    @Test
    void послеПримененияПрежниеПортретыНаМесте() throws IOException {
        rules("90_anime.txt", "portraits = {\n"
                + "\tanime_00 = { texturefile = \"gfx/models/portraits/anime/anime_00.png\" }\n"
                + "\tanime_01 = { texturefile = \"gfx/models/portraits/anime/anime_01.png\" }\n"
                + "}\n"
                + "portrait_groups = {\n\tmam9 = {\n\t\tdefault = anime_00\n"
                + "\t\tspecies = { set = { portraits = { anime_00 anime_01 } } }\n\t}\n}\n");
        Images.writePng(new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB),
                mod.resolve("gfx/models/portraits/anime/anime_00.png"));
        Images.writePng(new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB),
                mod.resolve("gfx/models/portraits/anime/anime_01.png"));
        byte[] before = Files.readAllBytes(mod.resolve("gfx/models/portraits/anime/anime_00.png"));
        images("new.png");

        new Applier(mod).apply(plan("mam9"));

        PortraitData after = PortraitScanner.readPortraits(mod);
        assertTrue(after.portraitsOf("mam9").containsAll(List.of("anime_00", "anime_01", "anime_02")),
                after.portraitsOf("mam9").toString());
        assertTrue(after.textures.containsKey("anime_00"), "прежнее объявление на месте");
        assertTrue(after.brokenTextures.isEmpty(), after.brokenTextures.toString());
        assertArrayEquals(before, Files.readAllBytes(mod.resolve("gfx/models/portraits/anime/anime_00.png")),
                "прежняя картинка не тронута ни одним пикселем");
    }

    @Test
    void нумеруетПоВсемОбъявленнымИменамМода() throws IOException {
        rules("90_anime.txt", "portraits = {\n"
                + "\tanime_00 = { texturefile = \"gfx/models/portraits/anime/anime_00.png\" }\n"
                + "\tanime_01 = { texturefile = \"gfx/models/portraits/anime/anime_01.png\" }\n"
                + "}\n"
                + "portrait_groups = {\n\tmam9 = {\n\t\tdefault = anime_00\n"
                + "\t\tspecies = { set = { portraits = { anime_00 } } }\n\t}\n}\n");
        images("new.png");

        // в группе стоит только anime_00, но anime_01 в моде объявлен: занимать его имя нельзя
        ChangeSet plan = plan("mam9");

        assertEquals("anime_02.png",
                ofKind(plan, Change.Kind.WRITE_IMAGE).get(0).target().getFileName().toString());
    }

    /** Главный портрет слота — это его default; дополнение умеет назначить им и добавляемый. */
    @Test
    void пометкаМеняетГлавногоУСлота() throws IOException {
        rules("90_anime.txt", "portraits = {\n"
                + "\tanime_00 = { texturefile = \"gfx/models/portraits/anime/anime_00.png\" }\n"
                + "}\n"
                + "portrait_groups = {\n\tmam9 = {\n\t\tdefault = anime_00\n"
                + "\t\tspecies = { set = { portraits = { anime_00 } } }\n\t}\n}\n");
        images("new.png");

        String text = textOf(plan("mam9", "new.png"), "90_anime.txt");

        assertTrue(text.contains("default = anime_01"), text);
        assertFalse(text.contains("default = anime_00"), text);
    }

    /** Пометить главным можно и то, что уже лежит: новые картинки для этого не нужны. */
    @Test
    void главнымМожетСтатьУжеЛежащийПортрет() throws IOException {
        rules("90_anime.txt", "portraits = {\n"
                + "\tanime_00 = { texturefile = \"gfx/models/portraits/anime/anime_00.png\" }\n"
                + "\tanime_01 = { texturefile = \"gfx/models/portraits/anime/anime_01.png\" }\n"
                + "}\n"
                + "portrait_groups = {\n\tmam9 = {\n\t\tdefault = anime_00\n"
                + "\t\tspecies = { set = { portraits = { anime_00 anime_01 } } }\n\t}\n}\n");
        images("new.png");

        String text = textOf(plan("mam9", "anime_01"), "90_anime.txt");

        assertTrue(text.contains("default = anime_01"), text);
    }

    @Test
    void вСвоёмНабореПомеченныйВстаётПервым() throws IOException {
        rules("zz_sps_neko.txt", "portraits = {\n"
                + "\tneko_00 = { texturefile = \"gfx/models/portraits/neko/neko_00.png\" }\n}\n");
        write("common/portrait_sets/zz_sps_neko.txt",
                "neko = {\n\tspecies_class = MAM\n\tportraits = {\n\t\t\"neko_00\"\n\t}\n}\n");
        images("new.png");

        String set = textOf(plan("neko", "new.png"), "common/portrait_sets/zz_sps_neko.txt");

        assertTrue(set.indexOf("\"neko_01\"") < set.indexOf("\"neko_00\""), set);
    }

    @Test
    void безПометкиГлавныйНеМеняется() throws IOException {
        rules("90_anime.txt", "portraits = {\n"
                + "\tanime_00 = { texturefile = \"gfx/models/portraits/anime/anime_00.png\" }\n"
                + "}\n"
                + "portrait_groups = {\n\tmam9 = {\n\t\tdefault = anime_00\n"
                + "\t\tspecies = { set = { portraits = { anime_00 } } }\n\t}\n}\n");
        images("new.png");

        assertEquals(textOf(plan("mam9"), "90_anime.txt"),
                textOf(plan("mam9", ""), "90_anime.txt"));
    }

    private ChangeSet plan(String target) throws IOException {
        return new PortraitSetAppender(Fixtures.game(), mod, "zz_sps_").plan(source, List.of(), target);
    }

    private ChangeSet plan(String target, String main) throws IOException {
        return new PortraitSetAppender(Fixtures.game(), mod, "zz_sps_")
                .plan(source, List.of(), target, main);
    }

    private void rules(String name, String text) throws IOException {
        write(PortraitScanner.PORTRAITS_DIR + "/" + name, text);
    }

    private void write(String relative, String text) throws IOException {
        Path file = mod.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    private void images(String... names) throws IOException {
        for (String name : names) {
            Images.writePng(new BufferedImage(100, 200, BufferedImage.TYPE_INT_ARGB), source.resolve(name));
        }
    }

    private static List<Change> ofKind(ChangeSet plan, Change.Kind kind) {
        return plan.changes().stream().filter(change -> change.kind() == kind).collect(Collectors.toList());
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
