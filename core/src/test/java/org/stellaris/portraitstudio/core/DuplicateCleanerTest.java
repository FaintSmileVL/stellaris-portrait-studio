package org.stellaris.portraitstudio.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.stellaris.portraitstudio.core.audit.Auditor;
import org.stellaris.portraitstudio.core.audit.Issue;
import org.stellaris.portraitstudio.core.img.Images;
import org.stellaris.portraitstudio.core.ops.Applier;
import org.stellaris.portraitstudio.core.ops.Change;
import org.stellaris.portraitstudio.core.ops.ChangeSet;
import org.stellaris.portraitstudio.core.ops.DuplicateCleaner;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Копию мало стереть с диска: без правки правил на её месте останется ссылка в никуда, и аудит
 * потом честно сообщит уже о поломке.
 */
class DuplicateCleanerTest {
    @TempDir
    Path mod;

    @Test
    void removesTheLaterCopyAndItsDeclaration() throws IOException {
        modWithACopy();

        apply(new DuplicateCleaner(mod, Set.of()).plan(duplicates(), false));

        assertFalse(Files.exists(mod.resolve("gfx/models/portraits/test/neko_01.png")));
        assertTrue(Files.exists(mod.resolve("gfx/models/portraits/test/neko_00.png")));
        String rules = rules();
        assertFalse(rules.contains("neko_01"), rules);
        assertTrue(rules.contains("neko_00"));
        // default вёл на копию: без замены группа осталась бы без портрета по умолчанию
        assertTrue(rules.contains("default = neko_00"), rules);
    }

    @Test
    void leavesNoBrokenReferencesBehind() throws IOException {
        modWithACopy();

        apply(plan());

        List<Issue> issues = new Auditor(Fixtures.game(), mod).run().issuesOf(Issue.Type.BROKEN_TEXTURE);
        assertTrue(issues.isEmpty(), "после чистки не должно остаться ссылок на удалённое: " + issues);
    }

    @Test
    void closesTheGapWithTheLastPictureOfTheSeries() throws IOException {
        modWithACopy();

        apply(plan());

        // была тройка neko_00, neko_01 (копия), neko_02 — последний занимает освободившийся номер
        Path images = mod.resolve("gfx/models/portraits/test");
        assertTrue(Files.exists(images.resolve("neko_01.png")));
        assertFalse(Files.exists(images.resolve("neko_02.png")));
        assertTrue(rules().contains("neko_01 = { texturefile"), rules());
        assertFalse(rules().contains("neko_02"), rules());
    }

    @Test
    void movesOnlyAsManyPicturesAsThereAreGaps() throws IOException {
        modWithSeries(8, 2);                             // копия — в середине, neko_02

        ChangeSet plan = plan();

        // сдвиг хвоста переименовал бы пять картинок, перестановка последней — одну
        assertEquals(1, plan.changes().stream()
                .filter(change -> change.kind() == Change.Kind.WRITE_IMAGE).count(),
                plan.notes().toString());
        apply(plan);
        Path images = mod.resolve("gfx/models/portraits/test");
        assertTrue(Files.exists(images.resolve("neko_02.png")));
        assertFalse(Files.exists(images.resolve("neko_07.png")));
        for (int at = 0; at <= 6; at++) {
            assertTrue(Files.exists(images.resolve(String.format("neko_%02d.png", at))),
                    "нумерация должна идти подряд, потерялся neko_" + at);
        }
    }

    @Test
    void keepsNamesThatScriptsCallByHand() throws IOException {
        modWithACopy();

        ChangeSet plan = new DuplicateCleaner(mod, Set.of("neko_02")).plan(duplicates());
        apply(plan);

        // имя зовёт скрипт: серию не переименовываем целиком, дырка меньшее зло
        assertTrue(rules().contains("neko_02"), rules());
    }

    @Test
    void leavesUntouchedFilesOutOfThePlan() throws IOException {
        modWithACopy();
        // чужой файл с хвостовыми пробелами: раньше он попадал в правку из-за одного лишь причёсывания
        Path other = mod.resolve(PortraitScanner.PORTRAITS_DIR).resolve("70_other.txt");
        Files.writeString(other, "portraits = {\n\tcat_00 = { texturefile = \"gfx/cat.png\" }   \n}\n");

        ChangeSet plan = plan();

        List<Path> touched = plan.changes().stream().map(Change::target).collect(Collectors.toList());
        assertFalse(touched.contains(other), "в правку попал файл, которого чистка не касается: " + touched);
    }

    @Test
    void keepsTheSetListAsLongAsItWas() {
        String before = "\t\tspecies = {\n"
                + "\t\t\tset = { portraits = { neko_00 neko_01 } }\n"
                + "\t\t\tadd = { portraits = { neko_02 neko_03 } }\n"
                + "\t\t}\n";

        String after = DuplicateCleaner.refillSetLists(before, Set.of("neko_01"));

        // set вытесняет ванильные портреты поштучно: укоротив его, мы вернули бы ваниль в слот
        assertTrue(after.contains("set = { portraits = { neko_00 neko_02 } }"), after);
        assertTrue(after.contains("add = { portraits = { neko_03 } }"), after);
    }

    @Test
    void dropsAnAddListThatRanEmpty() {
        String before = "\t\t\tset = { portraits = { a b } }\n\t\t\tadd = { portraits = { c } }\n";

        String after = DuplicateCleaner.refillSetLists(before, Set.of("a"));

        assertTrue(after.contains("set = { portraits = { b c } }"), after);
        assertFalse(after.contains("add"), after);
    }

    @Test
    void doesNothingWhenThereAreNoDuplicates() throws IOException {
        modWithACopy();

        ChangeSet plan = new DuplicateCleaner(mod, Set.of()).plan(List.of());

        assertTrue(plan.isEmpty());
        assertTrue(plan.notes().get(0).contains("не нашлось"));
    }

    private ChangeSet plan() throws IOException {
        return new DuplicateCleaner(mod, Set.of()).plan(duplicates());
    }

    private List<Issue> duplicates() throws IOException {
        return new Auditor(Fixtures.game(), mod).findDuplicateImages();
    }

    private void apply(ChangeSet plan) throws IOException {
        new Applier(mod).apply(plan);
    }

    private String rules() throws IOException {
        return Files.readString(mod.resolve(PortraitScanner.PORTRAITS_DIR).resolve("90_test.txt"));
    }

    /** neko_01 — точная копия neko_00, объявленная позже; neko_02 — самостоятельная картинка. */
    private void modWithACopy() throws IOException {
        Path images = mod.resolve("gfx/models/portraits/test");
        Images.writePng(colored(Color.RED), images.resolve("neko_00.png"));
        Files.copy(images.resolve("neko_00.png"), images.resolve("neko_01.png"));
        Images.writePng(colored(Color.BLUE), images.resolve("neko_02.png"));

        Path rules = mod.resolve(PortraitScanner.PORTRAITS_DIR).resolve("90_test.txt");
        Files.createDirectories(rules.getParent());
        Files.writeString(rules, "portraits = {\n"
                + "\tneko_00 = { texturefile = \"gfx/models/portraits/test/neko_00.png\" }\n"
                + "\tneko_01 = { texturefile = \"gfx/models/portraits/test/neko_01.png\" }\n"
                + "\tneko_02 = { texturefile = \"gfx/models/portraits/test/neko_02.png\" }\n"
                + "}\n"
                + "portrait_groups = {\n"
                + "\tmam1 = {\n"
                + "\t\tdefault = neko_01\n"
                + "\t\tspecies = { set = { portraits = { neko_00 neko_01 neko_02 } } }\n"
                + "\t}\n"
                + "}\n");
    }

    /** Серия из {@code count} портретов, где номер {@code copyAt} — точная копия первого. */
    private void modWithSeries(int count, int copyAt) throws IOException {
        Path images = mod.resolve("gfx/models/portraits/test");
        StringBuilder portraits = new StringBuilder("portraits = {\n");
        StringBuilder list = new StringBuilder();
        for (int at = 0; at < count; at++) {
            String name = String.format("neko_%02d", at);
            Path file = images.resolve(name + ".png");
            if (at == copyAt) {
                Files.copy(images.resolve("neko_00.png"), file);
            } else {
                Images.writePng(colored(new Color(20 * at, 90, 200 - 10 * at)), file);
            }
            portraits.append("\t").append(name)
                    .append(" = { texturefile = \"gfx/models/portraits/test/").append(name).append(".png\" }\n");
            list.append(name).append(' ');
        }
        portraits.append("}\n");

        Path rules = mod.resolve(PortraitScanner.PORTRAITS_DIR).resolve("90_test.txt");
        Files.createDirectories(rules.getParent());
        Files.writeString(rules, portraits + "portrait_groups = {\n\tmam1 = {\n\t\tdefault = neko_00\n"
                + "\t\tspecies = { set = { portraits = { " + list.toString().trim() + " } } }\n\t}\n}\n");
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
