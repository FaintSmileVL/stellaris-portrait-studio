package org.stellaris.portraitstudio.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.stellaris.portraitstudio.core.audit.Auditor;
import org.stellaris.portraitstudio.core.audit.Issue;
import org.stellaris.portraitstudio.core.img.Images;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Поиск копий читает все картинки мода — на настоящем моде это сотни мегабайт, поэтому он обязан
 * отчитываться о ходе и слушаться отмены.
 */
class DuplicateImagesTest {
    @TempDir
    Path mod;

    @Test
    void findsTheSamePictureUnderDifferentNames() throws IOException {
        modWithACopy();

        List<Issue> duplicates = new Auditor(Fixtures.game(), mod).findDuplicateImages();

        assertEquals(1, duplicates.size());
        assertEquals(Issue.Type.DUPLICATE_IMAGE, duplicates.get(0).type());
        assertEquals("gfx/models/portraits/test/copy.png", duplicates.get(0).subject());
        assertEquals("gfx/models/portraits/test/a.png", duplicates.get(0).detail());
    }

    @Test
    void countsEveryPictureItReads() throws IOException {
        modWithACopy();
        List<String> steps = new ArrayList<>();

        new Auditor(Fixtures.game(), mod).findDuplicateImages((done, total) -> steps.add(done + "/" + total));

        assertEquals(List.of("1/3", "2/3", "3/3"), steps);
    }

    @Test
    void stopsWhenAsked() throws IOException {
        modWithACopy();
        List<String> steps = new ArrayList<>();
        Progress stopAfterFirst = new Progress() {
            @Override
            public void step(int done, int total) {
                steps.add(done + "/" + total);
            }

            @Override
            public boolean cancelled() {
                return !steps.isEmpty();
            }
        };

        List<Issue> duplicates = new Auditor(Fixtures.game(), mod).findDuplicateImages(stopAfterFirst);

        assertEquals(1, steps.size());
        assertTrue(duplicates.isEmpty());
    }

    /** Мод из трёх портретов: две разные картинки и точная копия первой под другим именем. */
    private void modWithACopy() throws IOException {
        Path images = mod.resolve("gfx/models/portraits/test");
        Images.writePng(colored(Color.RED), images.resolve("a.png"));
        Images.writePng(colored(Color.BLUE), images.resolve("b.png"));
        Files.copy(images.resolve("a.png"), images.resolve("copy.png"));

        Path rules = mod.resolve(PortraitScanner.PORTRAITS_DIR).resolve("90_test.txt");
        Files.createDirectories(rules.getParent());
        Files.writeString(rules, "portraits = {\n"
                + "\ttest_a = { texturefile = \"gfx/models/portraits/test/a.png\" }\n"
                + "\ttest_b = { texturefile = \"gfx/models/portraits/test/b.png\" }\n"
                + "\ttest_copy = { texturefile = \"gfx/models/portraits/test/copy.png\" }\n"
                + "}\n");
    }

    private static BufferedImage colored(Color color) {
        BufferedImage image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(color);
        graphics.fillRect(0, 0, 8, 8);
        graphics.dispose();
        return image;
    }
}
