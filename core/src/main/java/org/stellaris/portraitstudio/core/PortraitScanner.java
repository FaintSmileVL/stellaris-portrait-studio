package org.stellaris.portraitstudio.core;

import org.stellaris.portraitstudio.core.paradox.ParadoxNode;
import org.stellaris.portraitstudio.core.paradox.ParadoxParser;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Читает портретные базы игры или мода. Ничего не печатает и ничего не пишет на диск.
 */
public class PortraitScanner {
    public static final String PORTRAIT_SETS_DIR = "common/portrait_sets";
    public static final String PORTRAITS_DIR = "gfx/portraits/portraits";

    /** Ключи блоков, внутри которых перечислены имена портретов набора. */
    private static final Set<String> SLOT_LIST_KEYS = new LinkedHashSet<>(Arrays.asList(
            "portraits", "non_randomized_portraits", "uplifted_portraits", "non_pre_ftl_portraits"));

    /**
     * Наборы портретов из {@code common/portrait_sets}. У большинства модов своих наборов нет —
     * тогда список пустой.
     */
    public static List<PortraitSet> readPortraitSets(Path root) throws IOException {
        List<PortraitSet> sets = new ArrayList<>();
        Path dir = root.resolve(PORTRAIT_SETS_DIR);
        if (!Files.isDirectory(dir)) {
            return sets;
        }
        for (Path file : listTxt(dir)) {
            for (ParadoxNode node : ParadoxParser.parse(file).children()) {
                if (!node.isBlock() || node.key() == null) {
                    continue;
                }
                PortraitSet set = new PortraitSet(node.key(), node.valueOf("species_class"));
                collectSlots(node, set.slots());
                sets.add(set);
            }
        }
        return sets;
    }

    /**
     * Имена-слоты набора. Берём только списки портретов, в том числе внутри conditional_portraits:
     * закавыченные значения встречаются и в условиях вида {@code host_has_dlc = "Leviathans Story Pack"}.
     */
    private static void collectSlots(ParadoxNode node, Set<String> into) {
        for (ParadoxNode child : node.children()) {
            if (!child.isBlock()) {
                continue;
            }
            if (SLOT_LIST_KEYS.contains(child.key())) {
                for (ParadoxNode entry : child.children()) {
                    if (entry.key() == null && entry.scalar() != null) {
                        into.add(entry.scalar());
                    }
                }
            } else {
                collectSlots(child, into);
            }
        }
    }

    public static PortraitData readPortraits(Path root) throws IOException {
        return readPortraits(root, null);
    }

    /**
     * @param skipFile имя файла, который надо пропустить — генераторы так исключают собственный
     *                 прошлый вывод, иначе он выглядел бы как уже сделанная работа.
     */
    public static PortraitData readPortraits(Path root, String skipFile) throws IOException {
        PortraitData data = new PortraitData();
        Path dir = root.resolve(PORTRAITS_DIR);
        if (!Files.isDirectory(dir)) {
            return data;
        }
        for (Path file : listTxt(dir)) {
            if (skipFile != null && skipFile.equals(file.getFileName().toString())) {
                continue;
            }
            ParadoxNode parsed = ParadoxParser.parse(file);

            for (ParadoxNode portraits : parsed.childrenByKey("portraits")) {
                for (ParadoxNode portrait : portraits.children()) {
                    if (portrait.key() == null) {
                        continue;
                    }
                    data.declared.add(portrait.key());
                    if (portrait.valueOf("entity") != null) {
                        data.entities.add(portrait.key());
                    }
                    String texture = portrait.valueOf("texturefile");
                    if (texture == null) {
                        continue;                       // ванильные портреты описаны моделью, без картинки
                    }
                    data.textures.put(portrait.key(), texture);
                    if (!Files.exists(root.resolve(texture))) {
                        data.brokenTextures.add(file.getFileName() + ": " + portrait.key() + " -> " + texture);
                    }
                }
            }

            for (ParadoxNode groups : parsed.childrenByKey("portrait_groups")) {
                for (ParadoxNode group : groups.children()) {
                    if (group.key() == null || !group.isBlock()) {
                        continue;
                    }
                    data.groups.add(group.key());
                    if (group.valueOf("default") != null) {
                        data.groupDefaults.put(group.key(), group.valueOf("default"));
                    }
                    if (usesAdd(group)) {
                        data.groupsUsingAdd.add(group.key());
                    }
                    Set<String> portraits = new LinkedHashSet<>();
                    collectReferences(group, portraits);
                    data.groupPortraits.put(group.key(), portraits);
                    data.referenced.addAll(portraits);
                }
            }
        }
        return data;
    }

    /**
     * Списки групп сливаются с ванильными: add дописывает свои портреты к уже добавленным,
     * и ваниль остаётся в выборе. Очищает список только set.
     */
    private static boolean usesAdd(ParadoxNode group) {
        for (ParadoxNode context : group.children()) {
            if (!context.isBlock()) {
                continue;
            }
            for (ParadoxNode block : context.children()) {
                if ("add".equals(block.key()) && block.firstByKey("portraits") != null) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Имена портретов внутри группы: default = X и списки portraits = { ... }. */
    private static void collectReferences(ParadoxNode group, Set<String> into) {
        String fallback = group.valueOf("default");
        if (fallback != null) {
            into.add(fallback);
        }
        for (ParadoxNode child : group.children()) {
            if ("portraits".equals(child.key())) {
                for (ParadoxNode entry : child.children()) {
                    if (entry.key() == null && entry.scalar() != null) {
                        into.add(entry.scalar());
                    }
                }
            }
            if (child.isBlock()) {
                collectReferences(child, into);
            }
        }
    }

    private static List<Path> listTxt(Path dir) throws IOException {
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.txt")) {
            for (Path path : stream) {
                files.add(path);
            }
        }
        files.sort(Comparator.comparing(Path::getFileName));
        return files;
    }
}
