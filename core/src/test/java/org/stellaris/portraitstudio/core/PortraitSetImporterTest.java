package org.stellaris.portraitstudio.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.stellaris.portraitstudio.core.img.Images;
import org.stellaris.portraitstudio.core.ops.Change;
import org.stellaris.portraitstudio.core.ops.ChangeSet;
import org.stellaris.portraitstudio.core.ops.PortraitSetImporter;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Импорт превращает папку картинок в набор, который перехватывает ванильный слот. */
class PortraitSetImporterTest {
    @TempDir
    Path mod;
    @TempDir
    Path source;

    @Test
    void declaresPortraitsAndGroupThatTakesOverTheSlot() throws IOException {
        images("b.png", "a.png");

        ChangeSet plan = plan();

        List<Change> images = ofKind(plan, Change.Kind.WRITE_IMAGE);
        assertEquals(2, images.size());
        // порядок задаётся именами файлов, а не порядком обхода папки
        assertEquals("neko_00.png", images.get(0).target().getFileName().toString());
        assertEquals(source.resolve("a.png"), images.get(0).imageSource());
        assertEquals(Images.PORTRAIT_HEIGHT, images.get(0).imageHeight());

        String text = onlyText(plan);
        assertTrue(text.contains("neko_00 = { texturefile = \"gfx/models/portraits/neko/neko_00.png\""));
        assertTrue(text.contains("\tmam9 = {"));
        assertTrue(text.contains("default = neko_00"));
        // ванильный mam9 показывает один портрет: столько же имён вытесняем через set,
        // остальное дописываем add, иначе список не станет длиннее ванильного
        assertTrue(text.contains("set = { portraits = { neko_00 } }"), text);
        assertTrue(text.contains("add = { portraits = { neko_01 } }"), text);
    }

    @Test
    void writesRulesUnderPrefixedName() throws IOException {
        images("a.png");

        Path target = onlyChange(plan(), Change.Kind.WRITE_TEXT).target();

        assertEquals(mod.resolve(PortraitScanner.PORTRAITS_DIR).resolve("zz_sps_neko.txt"), target);
    }

    /**
     * Имя нужно только файлам мода, и когда его не назвали, оно берётся от слота. Спрашивать
     * «имя набора» там, где набор не создаётся, а замещается ванильный слот, — приглашение
     * ошибиться: пользователь ищет в этом поле смысл, которого у него нет.
     */
    @Test
    void безИмениБерётЕгоОтСлота() throws IOException {
        images("a.png", "b.png");

        ChangeSet plan = new PortraitSetImporter(Fixtures.game(), mod, "zz_sps_")
                .plan(source, List.of(), "", "mam9");

        List<Change> images = ofKind(plan, Change.Kind.WRITE_IMAGE);
        assertEquals("mam9_00.png", images.get(0).target().getFileName().toString());
        assertEquals(mod.resolve("gfx/models/portraits/mam9/mam9_00.png"), images.get(0).target());
        assertEquals(mod.resolve(PortraitScanner.PORTRAITS_DIR).resolve("zz_sps_mam9.txt"),
                onlyChange(plan, Change.Kind.WRITE_TEXT).target());
        // слот перехватывается ровно так же, как и с названным именем
        assertTrue(onlyText(plan).contains("	mam9 = {"));
    }

    /**
     * Свой набор — не подмена ванильного облика, а новая раса в конструкторе. Проверяем всё, без
     * чего игра её не покажет: объявление портретов, сам набор, категорию (без неё набора нет в
     * редакторе империи) и локализацию во всех языках игры.
     */
    @Test
    void заводитСвойНаборИНеТрогаетВаниль() throws IOException {
        images("a.png", "b.png");

        ChangeSet plan = new PortraitSetImporter(Fixtures.game(), mod, "zz_sps_")
                .planNewSet(source, List.of(), "neko", "MAM", "Кошколюди");

        assertEquals("neko_00.png", ofKind(plan, Change.Kind.WRITE_IMAGE).get(0)
                .target().getFileName().toString());

        String portraits = textOf(plan, "gfx/portraits/portraits/zz_sps_neko.txt");
        assertTrue(portraits.contains("neko_00 = { texturefile = \"gfx/models/portraits/neko/neko_00.png\" }"),
                portraits);
        // подмены тут быть не должно: ванильные слоты остаются как были
        assertFalse(portraits.contains("portrait_groups"), portraits);

        String set = textOf(plan, "common/portrait_sets/zz_sps_neko.txt");
        assertTrue(set.contains("neko = {"), set);
        assertTrue(set.contains("species_class = MAM"), set);
        assertTrue(set.contains("\"neko_00\""), set);

        // без записи в категориях набор не появится в конструкторе империи
        String category = textOf(plan, "common/portrait_categories/zz_sps_neko.txt");
        assertTrue(category.contains("name = zz_sps_neko"), category);
        assertTrue(category.contains("neko"), category);

        String russian = textOf(plan, "localisation/russian/zz_sps_neko_l_russian.yml");
        assertTrue(russian.startsWith("\uFEFFl_russian:"), "локализация Paradox читается только с BOM");
        assertTrue(russian.contains("zz_sps_neko:0 \"Кошколюди\""), russian);
        assertEquals(10, plan.changes().stream()
                .filter(change -> change.target().toString().contains("localisation")).count(),
                "название кладём во все языки игры, иначе на чужом языке будет сырой ключ");
    }

    @Test
    void неЗаводитНаборСИменемВанильного() throws IOException {
        images("a.png");

        ChangeSet plan = new PortraitSetImporter(Fixtures.game(), mod, "zz_sps_")
                .planNewSet(source, List.of(), "mammalians", "MAM", "Свои");

        assertTrue(plan.isEmpty());
        assertTrue(plan.notes().get(0).contains("уже есть в игре"), plan.notes().toString());
    }

    /**
     * Имя своего набора — ловушка: создание пишет четыре файла с нуля, и прежний набор того же
     * имени исчез бы вместе со всеми портретами. Поэтому вместо плана — отказ и адрес, куда идти.
     */
    @Test
    void неСоздаётЗановоНаборКоторыйВМодеУжеЕсть() throws IOException {
        images("a.png");
        Files.createDirectories(mod.resolve(PortraitScanner.PORTRAIT_SETS_DIR));
        Files.writeString(mod.resolve(PortraitScanner.PORTRAIT_SETS_DIR).resolve("zz_sps_neko.txt"),
                "neko = {\n\tspecies_class = MAM\n\tportraits = {\n\t\t\"neko_00\"\n\t}\n}\n");

        ChangeSet plan = new PortraitSetImporter(Fixtures.game(), mod, "zz_sps_")
                .planNewSet(source, List.of(), "neko", "MAM", "Кошколюди");

        assertTrue(plan.isEmpty());
        assertTrue(plan.notes().get(0).contains("уже есть"), plan.notes().toString());
        assertTrue(plan.notes().get(0).contains("Добавить к тому"), plan.notes().toString());
    }

    /**
     * Обложки набора в игре нет, но главным портрет делают два рычага, и оба до сих пор заполняла
     * первая картинка папки. Теперь их задаёт пометка — а нумерация файлов при этом не меняется:
     * она идёт от порядка файлов и на неё завязаны имена в файлах правил.
     */
    @Test
    void помеченныйГлавнымСтановитсяDefaultСлота() throws IOException {
        images("a.png", "b.png", "c.png");

        ChangeSet plan = new PortraitSetImporter(Fixtures.game(), mod, "zz_sps_")
                .plan(source, List.of(), "neko", "mam9", "c.png");

        String text = onlyText(plan);
        assertTrue(text.contains("default = neko_02"), text);
        // нумерация осталась по порядку файлов: c.png как была третьей, так и осталась
        assertEquals("neko_02.png", ofKind(plan, Change.Kind.WRITE_IMAGE).get(2)
                .target().getFileName().toString());
        assertTrue(text.contains("set = { portraits = { neko_00 } }"), text);
    }

    @Test
    void помеченныйГлавнымСтоитПервымВСвоёмНаборе() throws IOException {
        images("a.png", "b.png", "c.png");

        ChangeSet plan = new PortraitSetImporter(Fixtures.game(), mod, "zz_sps_")
                .planNewSet(source, List.of(), "neko", "MAM", "Кошколюди", "b.png");

        String set = textOf(plan, "common/portrait_sets/zz_sps_neko.txt");
        assertEquals(List.of("neko_01", "neko_00", "neko_02"), quotedNames(set), set);
        String portraits = textOf(plan, "gfx/portraits/portraits/zz_sps_neko.txt");
        // объявления и файлы не переставляются: имя портрета жёстко связано с номером картинки
        assertTrue(portraits.indexOf("neko_00 = {") < portraits.indexOf("neko_01 = {"), portraits);
    }

    @Test
    void безПометкиПланТотЖеЧтоИРаньше() throws IOException {
        images("a.png", "b.png");

        String withoutMark = onlyText(new PortraitSetImporter(Fixtures.game(), mod, "zz_sps_")
                .plan(source, List.of(), "neko", "mam9"));
        String withEmptyMark = onlyText(new PortraitSetImporter(Fixtures.game(), mod, "zz_sps_")
                .plan(source, List.of(), "neko", "mam9", ""));

        assertEquals(withoutMark, withEmptyMark);
        assertTrue(withoutMark.contains("default = neko_00"), withoutMark);
    }

    @Test
    void говоритКогдаПомеченныйФайлНеВзят() throws IOException {
        images("a.png", "b.png");

        ChangeSet plan = new PortraitSetImporter(Fixtures.game(), mod, "zz_sps_")
                .plan(source, List.of("a.png"), "neko", "mam9", "b.png");

        assertTrue(onlyText(plan).contains("default = neko_00"));
        assertTrue(plan.notes().stream().anyMatch(note -> note.contains("не входит в выбранные")),
                plan.notes().toString());
    }

    private static List<String> quotedNames(String text) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("\"([a-z0-9_]+)\"")
                .matcher(text);
        List<String> names = new java.util.ArrayList<>();
        while (matcher.find()) {
            names.add(matcher.group(1));
        }
        return names;
    }

    private String textOf(ChangeSet plan, String suffix) {
        String wanted = suffix.replace('/', java.io.File.separatorChar);
        return plan.changes().stream()
                .filter(change -> change.kind() == Change.Kind.WRITE_TEXT)
                .filter(change -> change.target().toString().endsWith(wanted))
                .findFirst().orElseThrow(() -> new AssertionError("нет файла " + suffix))
                .text();
    }

    @Test
    void takesOnlyReadableImages() throws IOException {
        images("a.png");
        Files.writeString(source.resolve("readme.txt"), "не картинка");
        Files.createDirectory(source.resolve("nested"));

        assertEquals(1, ofKind(plan(), Change.Kind.WRITE_IMAGE).size());
    }

    @Test
    void takesOnlyTheChosenFiles() throws IOException {
        images("a.png", "b.png", "c.png");

        ChangeSet plan = new PortraitSetImporter(Fixtures.game(), mod, "zz_sps_")
                .plan(source, List.of("a.png", "c.png"), "neko", "mam9");

        List<Change> images = ofKind(plan, Change.Kind.WRITE_IMAGE);
        assertEquals(2, images.size());
        assertEquals(source.resolve("a.png"), images.get(0).imageSource());
        assertEquals(source.resolve("c.png"), images.get(1).imageSource());
        // нумерация идёт по выбранным, а не по месту файла в папке
        assertEquals("neko_01.png", images.get(1).target().getFileName().toString());
    }

    @Test
    void saysWhenChosenFilesAreGone() throws IOException {
        images("a.png");

        ChangeSet plan = new PortraitSetImporter(Fixtures.game(), mod, "zz_sps_")
                .plan(source, List.of("removed.png"), "neko", "mam9");

        assertTrue(plan.isEmpty());
        assertTrue(plan.notes().get(0).contains("выбранных"));
    }

    @Test
    void changesNothingWhenFolderHasNoImages() throws IOException {
        ChangeSet plan = plan();

        assertTrue(plan.isEmpty());
        assertTrue(plan.notes().get(0).contains("нет картинок"));
    }

    private ChangeSet plan() throws IOException {
        return new PortraitSetImporter(Fixtures.game(), mod, "zz_sps_").plan(source, "neko", "mam9");
    }

    private void images(String... names) throws IOException {
        for (String name : names) {
            Images.writePng(new BufferedImage(100, 200, BufferedImage.TYPE_INT_ARGB), source.resolve(name));
        }
    }

    private static List<Change> ofKind(ChangeSet plan, Change.Kind kind) {
        return plan.changes().stream().filter(change -> change.kind() == kind).collect(Collectors.toList());
    }

    private static Change onlyChange(ChangeSet plan, Change.Kind kind) {
        List<Change> found = ofKind(plan, kind);
        assertEquals(1, found.size());
        return found.get(0);
    }

    private static String onlyText(ChangeSet plan) {
        return onlyChange(plan, Change.Kind.WRITE_TEXT).text();
    }
}
