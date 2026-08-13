package org.stellaris.portraitstudio.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.stellaris.portraitstudio.core.img.Images;
import org.stellaris.portraitstudio.core.ops.Applier;
import org.stellaris.portraitstudio.core.ops.Change;
import org.stellaris.portraitstudio.core.ops.ChangeSet;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Единственное место, которое пишет на диск, — и единственная защита чужого мода от нас. */
class ApplierTest {
    @TempDir
    Path mod;

    @Test
    void writesTextCreatingMissingFolders() throws IOException {
        Path target = mod.resolve("gfx/portraits/portraits/zz_sps_new.txt");

        Applier.Result result = apply(Change.text(target, "portraits = {}"));

        assertEquals("portraits = {}", Files.readString(target));
        assertEquals(1, result.written);
        // прежних версий тут нет, но точка отката всё равно нужна: файл создали мы
        assertTrue(Files.readString(result.backup.resolve(Applier.MANIFEST))
                .contains("NEW gfx/portraits/portraits/zz_sps_new.txt"));
    }

    @Test
    void keepsPreviousVersionOfOverwrittenFile() throws IOException {
        Path target = mod.resolve("gfx/portraits/portraits/90_anime.txt");
        Files.createDirectories(target.getParent());
        Files.writeString(target, "прежние правила");

        Applier.Result result = apply(Change.text(target, "новые правила"));

        assertEquals("новые правила", Files.readString(target));
        assertNotNull(result.backup);
        assertEquals("прежние правила",
                Files.readString(result.backup.resolve("gfx/portraits/portraits/90_anime.txt")));
    }

    @Test
    void keepsDeletedFileInBackup() throws IOException {
        Path target = mod.resolve("gfx/portraits/portraits/zz_sps_old.txt");
        Files.createDirectories(target.getParent());
        Files.writeString(target, "то, что удаляем");

        Applier.Result result = apply(Change.delete(target));

        assertFalse(Files.exists(target));
        assertEquals(1, result.deleted);
        assertEquals("то, что удаляем",
                Files.readString(result.backup.resolve("gfx/portraits/portraits/zz_sps_old.txt")));
    }

    @Test
    void scalesImageToRequestedHeightKeepingProportions() throws IOException {
        Path source = mod.resolve("source.png");
        Images.writePng(new BufferedImage(100, 200, BufferedImage.TYPE_INT_ARGB), source);
        Path target = mod.resolve("gfx/models/portraits/neko/neko_00.png");

        apply(Change.image(target, source, Images.PORTRAIT_HEIGHT));

        BufferedImage written = Images.read(target);
        assertEquals(Images.PORTRAIT_HEIGHT, written.getHeight());
        assertEquals(190, written.getWidth());
    }

    @Test
    void readsSizeWithoutDecodingAndTellsWhatItWillBecome() throws IOException {
        Path source = mod.resolve("wide.png");
        Images.writePng(new BufferedImage(1000, 500, BufferedImage.TYPE_INT_ARGB), source);

        assertArrayEquals(new int[]{1000, 500}, Images.sizeOf(source));
        // портрет приводится к высоте 380, и по этой ширине видно, каким он станет в игре
        assertEquals(760, Images.widthAtHeight(1000, 500, Images.PORTRAIT_HEIGHT));
        assertEquals(Images.PORTRAIT_HEIGHT,
                Images.scaleToHeight(Images.read(source), Images.PORTRAIT_HEIGHT).getHeight());
        assertEquals(760, Images.scaleToHeight(Images.read(source), Images.PORTRAIT_HEIGHT).getWidth());
    }

    @Test
    void copiesImageAsIsWhenHeightIsNotSet() throws IOException {
        Path source = mod.resolve("source.png");
        Images.writePng(new BufferedImage(100, 200, BufferedImage.TYPE_INT_ARGB), source);
        Path target = mod.resolve("gfx/models/portraits/neko/neko_00.png");

        apply(Change.image(target, source, 0));

        assertEquals(200, Images.read(target).getHeight());
    }

    @Test
    void backupOfOneRunLandsInOneFolder() throws IOException {
        Path first = mod.resolve("a.txt");
        Path second = mod.resolve("b.txt");
        Files.writeString(first, "1");
        Files.writeString(second, "2");

        Applier.Result result = new Applier(mod).apply(new ChangeSet("две правки")
                .add(Change.text(first, "новое 1"))
                .add(Change.text(second, "новое 2")));

        assertTrue(Files.isRegularFile(result.backup.resolve("a.txt")));
        assertTrue(Files.isRegularFile(result.backup.resolve("b.txt")));
        assertEquals(Applier.BACKUP_DIR, result.backup.getParent().getFileName().toString());
    }

    @Test
    void restoreRemovesWhatWeCreated() throws IOException {
        Path target = mod.resolve("gfx/portraits/portraits/zz_sps_new.txt");
        Applier.Result applied = apply(Change.text(target, "portraits = {}"));

        Applier.Result restored = new Applier(mod).restore(applied.backup);

        assertFalse(Files.exists(target));
        assertEquals(1, restored.deleted);
    }

    @Test
    void restoreBringsBackOverwrittenAndDeletedFiles() throws IOException {
        Path overwritten = mod.resolve("gfx/portraits/portraits/90_anime.txt");
        Path removed = mod.resolve("gfx/portraits/portraits/80_old.txt");
        Files.createDirectories(overwritten.getParent());
        Files.writeString(overwritten, "прежние правила");
        Files.writeString(removed, "старый файл");

        Applier.Result applied = new Applier(mod).apply(new ChangeSet("правка")
                .add(Change.text(overwritten, "новые правила"))
                .add(Change.delete(removed)));
        new Applier(mod).restore(applied.backup);

        assertEquals("прежние правила", Files.readString(overwritten));
        assertEquals("старый файл", Files.readString(removed));
    }

    @Test
    void restoreSurvivesARenameThatReusesAName() throws IOException {
        // переименование b -> a: имя a в одной правке и удаляется, и создаётся заново
        Path first = mod.resolve("a.txt");
        Path second = mod.resolve("b.txt");
        Files.writeString(first, "первый");
        Files.writeString(second, "второй");

        Applier.Result applied = new Applier(mod).apply(new ChangeSet("переименование")
                .add(Change.delete(first))
                .add(Change.text(first, "второй"))
                .add(Change.delete(second)));
        new Applier(mod).restore(applied.backup);

        assertEquals("первый", Files.readString(first));
        assertEquals("второй", Files.readString(second));
    }

    @Test
    void listsBackupsNewestFirstWithTheirTitles() throws IOException {
        new Applier(mod).apply(new ChangeSet("первая правка").add(Change.text(mod.resolve("a.txt"), "1")));
        Path second = mod.resolve(Applier.BACKUP_DIR).resolve("29990101-000000");
        Files.createDirectories(second);
        Files.writeString(second.resolve(Applier.MANIFEST), "# вторая правка\nNEW b.txt\n");

        List<Applier.Point> points = new Applier(mod).backups();

        assertEquals(2, points.size());
        assertEquals("вторая правка", points.get(0).title);
        assertEquals(1, points.get(0).files);
        assertEquals("первая правка", points.get(1).title);
    }

    @Test
    void refusesFolderThatIsNotARestorePoint() throws IOException {
        Path stray = mod.resolve(Applier.BACKUP_DIR).resolve("случайная-папка");
        Files.createDirectories(stray);

        assertThrows(IOException.class, () -> new Applier(mod).restore(stray));
        assertTrue(new Applier(mod).backups().isEmpty());
    }

    private Applier.Result apply(Change change) throws IOException {
        return new Applier(mod).apply(new ChangeSet("тест").add(change));
    }
}
