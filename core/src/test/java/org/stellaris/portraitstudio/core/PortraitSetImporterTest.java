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
