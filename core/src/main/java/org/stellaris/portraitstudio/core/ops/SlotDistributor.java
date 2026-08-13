package org.stellaris.portraitstudio.core.ops;

import org.stellaris.portraitstudio.core.PortraitData;
import org.stellaris.portraitstudio.core.PortraitScanner;
import org.stellaris.portraitstudio.core.PortraitSet;
import org.stellaris.portraitstudio.core.img.Images;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Раздаёт портреты мода по всем слотам набора, чтобы у расы не осталось ванильных картинок.
 * <p>
 * Единица раздачи — папка, а не отдельная картинка: тематика наборов сохраняется. Если папок меньше,
 * чем слотов, самые большие режутся на части; если больше — самые маленькие склеиваются. Папка по
 * возможности остаётся на своём прежнем слоте.
 */
public class SlotDistributor {
    private final Path gameDir;
    private final Path modDir;
    private final String filePrefix;

    public SlotDistributor(Path gameDir, Path modDir, String filePrefix) {
        this.gameDir = gameDir;
        this.modDir = modDir;
        this.filePrefix = filePrefix;
    }

    /** Кусок раздачи: подписан папкой, из которой взяты портреты. */
    private static class Part {
        final String folder;
        final List<String> portraits;

        Part(String folder, List<String> portraits) {
            this.folder = folder;
            this.portraits = portraits;
        }
    }

    /**
     * @param onlySlots пусто — раздать на все слоты набора, иначе только на перечисленные
     */
    public ChangeSet plan(String setName, List<String> onlySlots) throws IOException {
        PortraitSet set = findSet(setName);
        if (set == null) {
            throw new IOException("Набор не найден в portrait_sets игры: " + setName);
        }
        PortraitData mod = PortraitScanner.readPortraits(modDir);

        List<String> slots = new ArrayList<>(set.slots());
        if (onlySlots != null && !onlySlots.isEmpty()) {
            slots.retainAll(onlySlots);
        }
        ChangeSet changeSet = new ChangeSet("Раздача набора " + set.name());
        if (slots.isEmpty()) {
            changeSet.note("Ни один из указанных слотов не входит в набор");
            return changeSet;
        }

        Map<String, List<String>> byFolder = foldersOf(set, mod);
        if (byFolder.isEmpty()) {
            changeSet.note("У мода нет ни одной картинки для этой расы");
            return changeSet;
        }

        List<Part> parts = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : byFolder.entrySet()) {
            parts.add(new Part(entry.getKey(), entry.getValue()));
        }
        parts = resize(parts, slots.size());
        Map<String, Part> assignment = assign(slots, parts, mod);
        // резать больше нечего: портретов меньше, чем слотов, и часть слотов останется ванильной
        List<String> starved = new ArrayList<>();
        for (String slot : slots) {
            if (!assignment.containsKey(slot)) {
                starved.add(slot);
            }
        }
        if (assignment.isEmpty()) {
            changeSet.note("Портретов мода не хватило ни на один слот набора");
            return changeSet;
        }

        StringBuilder text = new StringBuilder();
        text.append("# Раздача портретов по слотам набора ").append(set.name())
                .append(" (класс ").append(set.speciesClass()).append(").\n");
        text.append("# Сгенерировано Stellaris Portrait Studio. Сами портреты объявлены в файлах\n");
        text.append("# по папкам — здесь только группы.\n");
        text.append("portrait_groups = {\n");
        for (String slot : slots) {
            Part part = assignment.get(slot);
            if (part == null) {
                continue;
            }
            text.append("\t").append(slot).append(" = {\t\t# ").append(part.folder).append("\n");
            text.append("\t\tdefault = ").append(part.portraits.get(0)).append("\n");
            String joined = String.join(" ", part.portraits);
            // set, а не add: группы сливаются с ванильными, и add оставил бы ваниль в выборе
            for (String context : new String[]{"game_setup", "species", "pop", "leader", "ruler"}) {
                text.append("\t\t").append(context)
                        .append(" = { set = { portraits = { ").append(joined).append(" } } }\n");
            }
            text.append("\t}\n");
            changeSet.note(slot + " <- " + part.folder + " (" + part.portraits.size() + ")");
        }
        text.append("}\n");
        if (!starved.isEmpty()) {
            changeSet.note("Портретов не хватило, останутся ванильными: " + String.join(" ", starved));
        }

        Path target = modDir.resolve(PortraitScanner.PORTRAITS_DIR)
                .resolve(filePrefix + set.name() + "_slots.txt");
        return changeSet.add(Change.text(target, text.toString()));
    }

    private PortraitSet findSet(String name) throws IOException {
        List<PortraitSet> sets = PortraitScanner.readPortraitSets(gameDir);
        sets.addAll(PortraitScanner.readPortraitSets(modDir));
        for (PortraitSet set : sets) {
            if (set.name().equals(name)) {
                return set;
            }
        }
        return null;
    }

    /** Портреты расы, сгруппированные по папке; копии одной картинки отбрасываются. */
    private Map<String, List<String>> foldersOf(PortraitSet set, PortraitData mod) {
        Set<String> portraits = new LinkedHashSet<>();
        for (String slot : set.slots()) {
            portraits.addAll(mod.portraitsOf(slot));
            if (mod.textures.containsKey(slot)) {
                portraits.add(slot);                     // слот, закрытый прямой подменой текстуры
            }
        }
        Map<String, List<String>> byFolder = new LinkedHashMap<>();
        Set<String> seenContent = new LinkedHashSet<>();
        for (String portrait : portraits) {
            String texture = mod.textures.get(portrait);
            if (texture == null) {
                continue;
            }
            // одна и та же картинка попадается в разных папках под разными именами — иначе два
            // слота получили бы одно и то же, как было у дриад big и mid
            String fingerprint = Images.contentHash(modDir.resolve(texture));
            if (fingerprint != null && !seenContent.add(fingerprint)) {
                continue;
            }
            byFolder.computeIfAbsent(folderOf(texture), key -> new ArrayList<>()).add(portrait);
        }
        return byFolder;
    }

    private static String folderOf(String texturefile) {
        String[] pieces = texturefile.split("/");
        return pieces.length >= 2 ? pieces[pieces.length - 2] : texturefile;
    }

    /** Доводит число кусков до числа слотов: большие режем пополам, маленькие склеиваем. */
    private static List<Part> resize(List<Part> parts, int wanted) {
        List<Part> result = new ArrayList<>(parts);
        while (result.size() < wanted) {
            result.sort(Comparator.comparingInt((Part p) -> -p.portraits.size()));
            Part biggest = result.remove(0);
            if (biggest.portraits.size() < 2) {          // резать больше нечего
                result.add(biggest);
                break;
            }
            int half = biggest.portraits.size() / 2;
            result.add(new Part(biggest.folder, new ArrayList<>(biggest.portraits.subList(0, half))));
            result.add(new Part(biggest.folder,
                    new ArrayList<>(biggest.portraits.subList(half, biggest.portraits.size()))));
        }
        while (result.size() > wanted) {
            result.sort(Comparator.comparingInt(p -> p.portraits.size()));
            Part first = result.remove(0);
            Part second = result.remove(0);
            List<String> merged = new ArrayList<>(first.portraits);
            merged.addAll(second.portraits);
            result.add(new Part(first.folder + "+" + second.folder, merged));
        }
        result.sort(Comparator.comparingInt((Part p) -> -p.portraits.size()));
        return result;
    }

    /** Сначала возвращаем папку на её прежний слот, остальное раздаём по порядку. */
    private Map<String, Part> assign(List<String> slots, List<Part> parts, PortraitData mod) {
        Map<String, Part> assignment = new LinkedHashMap<>();
        List<Part> free = new ArrayList<>(parts);
        for (String slot : slots) {
            String current = currentFolder(slot, mod);
            if (current == null) {
                continue;
            }
            for (Part part : free) {
                if (part.folder.equals(current)) {
                    assignment.put(slot, part);
                    free.remove(part);
                    break;
                }
            }
        }
        for (String slot : slots) {
            if (!assignment.containsKey(slot) && !free.isEmpty()) {
                assignment.put(slot, free.remove(0));
            }
        }
        return assignment;
    }

    private String currentFolder(String slot, PortraitData mod) {
        for (String portrait : mod.portraitsOf(slot)) {
            String texture = mod.textures.get(portrait);
            if (texture != null) {
                return folderOf(texture);
            }
        }
        String texture = mod.textures.get(slot);
        return texture == null ? null : folderOf(texture);
    }
}
