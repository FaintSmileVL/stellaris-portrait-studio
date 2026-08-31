package org.stellaris.portraitstudio.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.stellaris.portraitstudio.core.img.Images;
import org.stellaris.portraitstudio.core.ops.Change;
import org.stellaris.portraitstudio.core.ops.ChangeSet;
import org.stellaris.portraitstudio.core.ops.FolderClashFixer;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Папка мода, отличающаяся от ванильной только регистром. Windows считает такие имена одним и тем
 * же, а движок — разными: ванильные текстуры и модели он объявляет дважды и засыпает лог. На живом
 * моде так набралось 370 строк, и виновата была наша же перекладка.
 */
class FolderClashFixerTest {
    @TempDir
    Path game;
    @TempDir
    Path mod;

    @Test
    void переименовываетПапкуИПереписываетПутиВПравилах() throws IOException {
        vanillaFolder("aquatic");
        picture("AQUATIC/aquatics/aqu1/aqu1_00.png");
        rules("zz_sps_aqu1.txt", "portraits = {\n"
                + "\taqu1_00 = { texturefile = \"gfx/models/portraits/AQUATIC/aquatics/aqu1/aqu1_00.png\" }\n"
                + "}\n");

        ChangeSet plan = new FolderClashFixer(game, mod).plan();

        String text = textOf(plan, "zz_sps_aqu1.txt");
        assertTrue(text.contains("gfx/models/portraits/_AQUATIC/aquatics/aqu1/aqu1_00.png"), text);
        assertEquals(List.of("gfx/models/portraits/_AQUATIC/aquatics/aqu1/aqu1_00.png"),
                targets(plan, Change.Kind.WRITE_IMAGE));
        assertEquals(List.of("gfx/models/portraits/AQUATIC/aquatics/aqu1/aqu1_00.png"),
                targets(plan, Change.Kind.DELETE), "прежняя картинка уходит, а не остаётся копией");
    }

    /** Папка с ванильным именем буква в букву — это дополнение ванильной, движок её понимает. */
    @Test
    void совпадениеБуквaВБуквуНеТрогает() throws IOException {
        vanillaFolder("aquatic");
        picture("aquatic/aqu1_00.png");

        ChangeSet plan = new FolderClashFixer(game, mod).plan();

        assertTrue(plan.isEmpty(), "менять нечего");
        assertTrue(plan.notes().get(0).contains("нет"), plan.notes().toString());
    }

    @Test
    void чужиеПапкиНеТрогаются() throws IOException {
        vanillaFolder("aquatic");
        picture("neko/neko_00.png");

        assertTrue(new FolderClashFixer(game, mod).plan().isEmpty());
    }

    /** Если «_ИМЯ» уже занято, берём следующее свободное — молча затирать чужое нельзя. */
    @Test
    void подбираетСвободноеИмяЕслиПодчёркнутоеЗанято() throws IOException {
        vanillaFolder("necroid");
        picture("NECROID/nec1_00.png");
        picture("_NECROID/old_00.png");

        ChangeSet plan = new FolderClashFixer(game, mod).plan();

        assertEquals(List.of("gfx/models/portraits/__NECROID/nec1_00.png"),
                targets(plan, Change.Kind.WRITE_IMAGE));
    }

    private void vanillaFolder(String name) throws IOException {
        Files.createDirectories(game.resolve("gfx/models/portraits").resolve(name));
    }

    private void picture(String relative) throws IOException {
        Images.writePng(new BufferedImage(4, 8, BufferedImage.TYPE_INT_ARGB),
                mod.resolve("gfx/models/portraits").resolve(relative));
    }

    private void rules(String name, String text) throws IOException {
        Path file = mod.resolve(PortraitScanner.PORTRAITS_DIR).resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    private List<String> targets(ChangeSet plan, Change.Kind kind) {
        List<String> paths = new ArrayList<>();
        for (Change change : plan.changes()) {
            if (change.kind() == kind) {
                paths.add(mod.relativize(change.target()).toString().replace('\\', '/'));
            }
        }
        return paths;
    }

    private static String textOf(ChangeSet plan, String suffix) {
        return plan.changes().stream()
                .filter(change -> change.kind() == Change.Kind.WRITE_TEXT)
                .filter(change -> change.target().toString().endsWith(suffix))
                .findFirst().orElseThrow(() -> new AssertionError("нет файла " + suffix + ": "
                        + plan.changes().stream().map(change -> change.target().toString())
                        .collect(Collectors.joining(", "))))
                .text();
    }
}
