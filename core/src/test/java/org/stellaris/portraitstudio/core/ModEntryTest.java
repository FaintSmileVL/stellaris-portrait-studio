package org.stellaris.portraitstudio.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Папку от мода отличает descriptor.mod — по нему игра мод и находит. */
class ModEntryTest {
    @TempDir
    Path dir;

    @Test
    void folderWithoutDescriptorIsNotAMod() {
        assertFalse(ModEntry.isMod(dir));
        assertNull(ModEntry.read(dir, false));
    }

    @Test
    void readsWhatDescriptorSays() throws IOException {
        descriptor("name=\"Anime Girls\"\nversion=\"1.15\"\nsupported_version=\"v4.4.*\"\n");

        ModEntry mod = ModEntry.read(dir, false);

        assertTrue(ModEntry.isMod(dir));
        assertEquals("Anime Girls", mod.name());
        assertEquals("1.15", mod.version());
        assertEquals("v4.4.*", mod.supportedVersion());
        assertFalse(mod.isWorkshop());
    }

    @Test
    void fallsBackToFolderNameWhenDescriptorHasNoName() throws IOException {
        descriptor("version=\"1.0\"\n");

        assertEquals(dir.getFileName().toString(), ModEntry.read(dir, true).name());
    }

    @Test
    void seesPortraitsOnlyWhenTheFolderExists() throws IOException {
        descriptor("name=\"Test\"\n");

        assertFalse(ModEntry.read(dir, false).hasPortraits());
        Files.createDirectories(dir.resolve(PortraitScanner.PORTRAITS_DIR));
        assertTrue(ModEntry.read(dir, false).hasPortraits());
    }

    private void descriptor(String text) throws IOException {
        Files.writeString(dir.resolve(ModEntry.DESCRIPTOR), text);
    }
}
