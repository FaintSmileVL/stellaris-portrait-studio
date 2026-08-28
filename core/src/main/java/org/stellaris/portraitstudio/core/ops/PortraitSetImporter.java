package org.stellaris.portraitstudio.core.ops;

import org.stellaris.portraitstudio.core.PortraitScanner;
import org.stellaris.portraitstudio.core.img.Images;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Заводит новый набор портретов из папки с картинками: приводит их к нужной высоте, раскладывает
 * под единым именем и пишет файл правил, который перехватывает выбранный ванильный слот.
 */
public class PortraitSetImporter {
    private final Path gameDir;
    private final Path modDir;
    private final String filePrefix;

    /** @param gameDir нужен, чтобы знать, сколько ванильных портретов вытесняет набор; может быть null */
    public PortraitSetImporter(Path gameDir, Path modDir, String filePrefix) {
        this.gameDir = gameDir;
        this.modDir = modDir;
        this.filePrefix = filePrefix;
    }

    public ChangeSet plan(Path sourceDir, String setName, String slot) throws IOException {
        return plan(sourceDir, List.of(), setName, slot);
    }

    /**
     * @param sourceDir папка с картинками
     * @param only      имена файлов, которые брать; пустой список — вся папка
     * @param setName   имя для файлов мода: станет и папкой, и префиксом имён портретов.
     *                  Пусто — подберём сами от слота, см. {@link #nameFor(String)}
     * @param slot      ванильный слот, который набор перехватывает
     */
    public ChangeSet plan(Path sourceDir, List<String> only, String setName, String slot) throws IOException {
        setName = setName == null || setName.isBlank() ? nameFor(slot) : setName.trim();
        ChangeSet changeSet = new ChangeSet("Импорт набора " + setName);
        List<Path> images = Images.listImages(sourceDir);
        if (only != null && !only.isEmpty()) {
            images.removeIf(image -> !only.contains(image.getFileName().toString()));
            if (images.isEmpty()) {
                changeSet.note("Ни одного из выбранных файлов в папке нет");
                return changeSet;
            }
        }
        if (images.isEmpty()) {
            changeSet.note("В папке нет картинок поддерживаемых форматов");
            return changeSet;
        }

        String gfxDir = "gfx/models/portraits/" + setName;
        List<String> names = new ArrayList<>();
        for (int i = 0; i < images.size(); i++) {
            String name = String.format(Locale.ROOT, "%s_%02d", setName, i);
            names.add(name);
            changeSet.add(Change.image(modDir.resolve(gfxDir).resolve(name + ".png"),
                    images.get(i), Images.PORTRAIT_HEIGHT));
        }

        StringBuilder text = new StringBuilder();
        text.append("# Набор ").append(setName).append(", перехватывает слот ").append(slot).append(".\n");
        text.append("# Сгенерировано Stellaris Portrait Studio.\n");
        text.append("portraits = {\n");
        for (String name : names) {
            text.append("\t").append(name).append(" = { texturefile = \"")
                    .append(gfxDir).append("/").append(name).append(".png\"   }\n");
        }
        text.append("}\n");
        text.append("portrait_groups = {\n");
        int vanillaCount = gameDir == null ? 1
                : SlotDistributor.vanillaCount(PortraitScanner.readPortraits(gameDir), slot);
        GroupWriter.group(text, slot, names, vanillaCount);
        text.append("}\n");

        changeSet.add(Change.text(modDir.resolve(PortraitScanner.PORTRAITS_DIR)
                .resolve(filePrefix + setName + ".txt"), text.toString()));
        changeSet.note(images.size() + " картинок приведены к высоте " + Images.PORTRAIT_HEIGHT + " px");
        changeSet.note("Слот " + slot + " будет показывать этот набор");
        return changeSet;
    }

    /**
     * Имя для файлов, когда его не назвали.
     * <p>
     * На игру оно не влияет: это папка картинок и префикс имён портретов, а слот перехватывается
     * записью в portrait_groups. Поэтому подобрать его можно самим — и лучше самим, чем звать
     * мододела придумывать «имя набора» там, где набор не создаётся, а замещается ванильный слот.
     * <p>
     * Берём имя самого слота: тогда и папка, и портреты, и файл правил прямо называют то, что
     * заменяют. Столкнуться с ванильным именем не выйдет — проверено по игре: ни для одного из
     * 341 слота нет портрета вида {@code слот_NN} среди 586 ванильных имён.
     */
    public static String nameFor(String slot) {
        return slot;
    }
}
