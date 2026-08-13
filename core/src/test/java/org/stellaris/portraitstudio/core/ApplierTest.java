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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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
        assertNull(result.backup);                       // ничего не перезаписано — и бэкапа нет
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

    private Applier.Result apply(Change change) throws IOException {
        return new Applier(mod).apply(new ChangeSet("тест").add(change));
    }
}
