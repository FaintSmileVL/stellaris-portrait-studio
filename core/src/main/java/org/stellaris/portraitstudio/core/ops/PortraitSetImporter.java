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
    private final Path modDir;
    private final String filePrefix;

    public PortraitSetImporter(Path modDir, String filePrefix) {
        this.modDir = modDir;
        this.filePrefix = filePrefix;
    }

    public ChangeSet plan(Path sourceDir, String setName, String slot) throws IOException {
        return plan(sourceDir, List.of(), setName, slot);
    }

    /**
     * @param sourceDir папка с картинками
     * @param only      имена файлов, которые брать; пустой список — вся папка
     * @param setName   имя набора: станет и папкой, и префиксом имён портретов
     * @param slot      ванильный слот, который набор перехватывает
     */
    public ChangeSet plan(Path sourceDir, List<String> only, String setName, String slot) throws IOException {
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
        text.append("\t").append(slot).append(" = {\n");
        text.append("\t\tdefault = ").append(names.get(0)).append("\n");
        String joined = String.join(" ", names);
        // set очищает ванильный список; с add ванильные портреты остались бы в выборе
        for (String context : new String[]{"game_setup", "species", "pop", "leader", "ruler"}) {
            text.append("\t\t").append(context)
                    .append(" = { set = { portraits = { ").append(joined).append(" } } }\n");
        }
        text.append("\t}\n");
        text.append("}\n");

        changeSet.add(Change.text(modDir.resolve(PortraitScanner.PORTRAITS_DIR)
                .resolve(filePrefix + setName + ".txt"), text.toString()));
        changeSet.note(images.size() + " картинок приведены к высоте " + Images.PORTRAIT_HEIGHT + " px");
        changeSet.note("Слот " + slot + " будет показывать этот набор");
        return changeSet;
    }
}
