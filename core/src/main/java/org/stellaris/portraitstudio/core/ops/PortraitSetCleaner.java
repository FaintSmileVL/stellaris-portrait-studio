package org.stellaris.portraitstudio.core.ops;

import org.stellaris.portraitstudio.core.PortraitData;
import org.stellaris.portraitstudio.core.PortraitScanner;
import org.stellaris.portraitstudio.core.PortraitSet;
import org.stellaris.portraitstudio.core.paradox.ParadoxEdit;
import org.stellaris.portraitstudio.core.paradox.ParadoxNode;
import org.stellaris.portraitstudio.core.paradox.ParadoxParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Снимает то, что мод добавил: перехваченный ванильный слот возвращается к ванили, свой набор
 * мода исчезает из конструктора империи.
 * <p>
 * Обратная операция к импорту и дополнению, и в ней нет ничего от них симметричного: импорт знает,
 * что пишет, а очистка вынуждена разбирать написанное — в том числе руками и не нами. Поэтому
 * правило одно: трогаем ровно то, что относится к цели, а файл, где рядом лежит чужая работа,
 * правим по месту и оставляем на диске. Целиком удаляются только те файлы, в которых после этого
 * не остаётся ничего, кроме комментариев.
 * <p>
 * Картинка удаляется вместе с объявлением, но лишь когда на портрет больше никто не ссылается:
 * одно и то же имя нередко стоит в двух слотах сразу, и молча вынести его вместе с файлом
 * значило бы сломать второй.
 */
public class PortraitSetCleaner {
    private final Path modDir;

    public PortraitSetCleaner(Path modDir) {
        this.modDir = modDir;
    }

    /**
     * @param targets имена целей: ванильный слот, который мод закрыл, или свой набор мода
     * @param only    имена портретов, которые надо снять; пусто — цель целиком
     */
    public ChangeSet plan(List<String> targets, List<String> only) throws IOException {
        ChangeSet changeSet = new ChangeSet("Очистка: " + String.join(", ", targets));
        if (targets == null || targets.isEmpty()) {
            return changeSet.note("Не выбрано, что очищать");
        }
        PortraitData mod = PortraitScanner.readPortraits(modDir);
        List<PortraitSet> ownSets = PortraitScanner.readPortraitSets(modDir);
        Workspace files = new Workspace();
        Set<String> doomed = new LinkedHashSet<>();

        for (String target : targets) {
            PortraitSet own = null;
            for (PortraitSet set : ownSets) {
                if (set.name().equals(target)) {
                    own = set;
                    break;
                }
            }
            if (own != null) {
                cleanOwnSet(own, only, mod, files, doomed, changeSet);
            } else {
                cleanSlot(target, only, mod, files, doomed, changeSet);
            }
        }
        if (doomed.isEmpty()) {
            return changeSet;
        }
        dropDeclarations(doomed, mod, files, changeSet);
        files.emit(changeSet);
        return changeSet;
    }

    /**
     * Перехваченный ванильный слот. Уходит группа — и слот сам собой становится ванильным: игра
     * берёт портреты набора, а подменять их больше нечем.
     */
    private void cleanSlot(String slot, List<String> only, PortraitData mod, Workspace files,
                           Set<String> doomed, ChangeSet changeSet) throws IOException {
        if (!mod.covers(slot)) {
            changeSet.note("Слот " + slot + " мод не закрывал — очищать нечего");
            return;
        }
        Set<String> ours = new LinkedHashSet<>();
        for (String name : mod.portraitsOf(slot)) {
            if (mod.declaredIn.containsKey(name)) {
                ours.add(name);                             // ванильные имена в списках — не наши
            }
        }
        if (mod.textures.containsKey(slot)) {
            ours.add(slot);                                 // старая подмена картинкой по имени слота
        }
        Set<String> going = chosen(ours, only, slot, changeSet);
        if (going.isEmpty()) {
            return;
        }
        Set<String> staying = new LinkedHashSet<>(ours);
        staying.removeAll(going);
        doomed.addAll(going);

        for (Path file : files.rules()) {
            String text = files.text(file);
            if (group(text, slot) == null) {
                continue;
            }
            files.put(file, staying.isEmpty() ? withoutGroup(text, slot) : withoutNames(text, slot, going, staying));
        }
        changeSet.note(staying.isEmpty()
                ? "Слот " + slot + " снова станет ванильным: было портретов " + ours.size()
                : "Слот " + slot + ": было портретов " + ours.size() + ", останется " + staying.size());
    }

    /** Группа слота целиком; опустевший portrait_groups тоже уходит — пустой блок ничего не значит. */
    private String withoutGroup(String text, String slot) throws IOException {
        String updated = ParadoxEdit.removeBlock(text, List.of("portrait_groups"), slot);
        if (updated == null) {
            return text;
        }
        ParadoxNode groups = ParadoxParser.parseText(updated).firstByKey("portrait_groups");
        if (groups != null && groups.children().isEmpty()) {
            String bare = ParadoxEdit.removeBlock(updated, List.of(), "portrait_groups");
            return bare == null ? updated : bare;
        }
        return updated;
    }

    /**
     * Часть портретов слота: имена уходят из списков, а вместе с ними — контексты, в которых после
     * этого не осталось ни одного имени. Пустой {@code set = { portraits = { } }} не безобиден —
     * он очищает список и оставляет слот вообще без лиц.
     */
    private String withoutNames(String text, String slot, Set<String> going, Set<String> staying)
            throws IOException {
        String updated = ParadoxEdit.removeNames(text, List.of("portrait_groups", slot), going);
        if (updated == null) {
            return text;
        }
        for (String context : GroupWriter.CONTEXTS) {
            ParadoxNode group = group(updated, slot);
            ParadoxNode block = group == null ? null : group.firstByKey(context);
            if (block == null || !names(block).isEmpty()) {
                continue;
            }
            String without = ParadoxEdit.removeBlock(updated, List.of("portrait_groups", slot), context);
            if (without != null) {
                updated = without;
            }
        }
        ParadoxNode group = group(updated, slot);
        String main = group == null ? null : group.valueOf("default");
        if (main != null && going.contains(main)) {
            // главный портрет слота уходит: без замены игра открыла бы конструктор на пустоте
            String replaced = ParadoxEdit.replaceValue(updated, List.of("portrait_groups", slot),
                    "default", staying.iterator().next());
            if (replaced != null) {
                updated = replaced;
            }
        }
        return updated;
    }

    /**
     * Свой набор мода. Здесь одной группой не обойтись: набор объявлен в portrait_sets, назван в
     * категории и переведён в локализации — без этого он не показался бы игроку, и без этого же
     * не исчезнет полностью.
     */
    private void cleanOwnSet(PortraitSet set, List<String> only, PortraitData mod, Workspace files,
                             Set<String> doomed, ChangeSet changeSet) throws IOException {
        if (set.file() == null) {
            changeSet.note("Не нашёлся файл набора " + set.name());
            return;
        }
        Set<String> ours = new LinkedHashSet<>(set.slots());
        Set<String> going = chosen(ours, only, set.name(), changeSet);
        if (going.isEmpty()) {
            return;
        }
        Set<String> staying = new LinkedHashSet<>(ours);
        staying.removeAll(going);
        doomed.addAll(going);

        String text = files.text(set.file());
        if (staying.isEmpty()) {
            // набор без портретов игра всё равно покажет — пустой строкой в конструкторе империи,
            // поэтому последний портрет уносит с собой и сам набор
            String updated = ParadoxEdit.removeBlock(text, List.of(), set.name());
            files.put(set.file(), updated == null ? text : updated);
            dropCategory(set.name(), files, changeSet);
            changeSet.note("Набор " + set.name() + " исчезнет из конструктора империи: было портретов "
                    + ours.size());
        } else {
            String updated = ParadoxEdit.removeNames(text, List.of(set.name()), going);
            files.put(set.file(), updated == null ? text : updated);
            changeSet.note("Набор " + set.name() + ": было портретов " + ours.size()
                    + ", останется " + staying.size());
        }
    }

    /**
     * Категория набора и её название. Категория своя у каждого набора, но проверяем: если она
     * перечисляет ещё чьи-то наборы, уходит только имя, а сама она остаётся.
     */
    private void dropCategory(String setName, Workspace files, ChangeSet changeSet) throws IOException {
        for (Path file : files.categories()) {
            String text = files.text(file);
            for (ParadoxNode category : ParadoxParser.parseText(text).children()) {
                ParadoxNode sets = category.isBlock() ? category.firstByKey("sets") : null;
                if (sets == null || !names(sets).contains(setName)) {
                    continue;
                }
                if (names(sets).size() > 1) {
                    String trimmed = ParadoxEdit.removeNames(text, List.of(category.key(), "sets"),
                            Set.of(setName));
                    if (trimmed != null) {
                        files.put(file, trimmed);
                        text = trimmed;
                        changeSet.note("Из категории " + category.key() + " убрано имя набора");
                    }
                    continue;
                }
                String updated = ParadoxEdit.removeBlock(text, List.of(), category.key());
                if (updated != null) {
                    files.put(file, updated);
                    text = updated;
                }
                dropLocalisation(category.valueOf("name"), files, changeSet);
            }
        }
    }

    /**
     * Строки перевода названия. Локализация — не скрипт, а построчный yml, поэтому и правится
     * построчно: уходит строка с ключом, файл остаётся, если в нём есть чужие строки.
     */
    private void dropLocalisation(String key, Workspace files, ChangeSet changeSet) throws IOException {
        if (key == null || key.isBlank()) {
            return;
        }
        int touched = 0;
        for (Path file : files.localisation()) {
            String text = files.text(file);
            List<String> kept = new ArrayList<>();
            boolean found = false;
            for (String line : text.split("\n", -1)) {
                if (line.trim().startsWith(key + ":")) {
                    found = true;
                    continue;
                }
                kept.add(line);
            }
            if (found) {
                files.put(file, String.join("\n", kept));
                touched++;
            }
        }
        if (touched > 0) {
            changeSet.note("Название набора убрано из локализации: файлов " + touched);
        }
    }

    /**
     * Объявления портретов и сами картинки. Имя, на которое после правок ещё кто-то ссылается,
     * остаётся жить: списки слотов пересекаются чаще, чем кажется.
     */
    private void dropDeclarations(Set<String> doomed, PortraitData mod, Workspace files,
                                  ChangeSet changeSet) throws IOException {
        Set<String> used = stillUsed(files);
        Set<String> kept = new LinkedHashSet<>();
        Set<String> removed = new LinkedHashSet<>();
        for (String name : doomed) {
            if (used.contains(name)) {
                kept.add(name);
                continue;
            }
            for (Path file : files.rules()) {
                String text = files.text(file);
                String updated = ParadoxEdit.removeBlock(text, List.of("portraits"), name);
                if (updated == null) {
                    continue;
                }
                ParadoxNode portraits = ParadoxParser.parseText(updated).firstByKey("portraits");
                if (portraits != null && portraits.children().isEmpty()) {
                    String bare = ParadoxEdit.removeBlock(updated, List.of(), "portraits");
                    updated = bare == null ? updated : bare;
                }
                files.put(file, updated);
            }
            removed.add(name);
        }
        if (!kept.isEmpty()) {
            changeSet.note("Остаются, потому что на них ссылаются и другие слоты: "
                    + String.join(" ", kept));
        }
        dropImages(removed, mod, files, changeSet);
    }

    /** Картинки снятых портретов: только внутри мода и только те, на которые больше нет ссылок. */
    private void dropImages(Set<String> removed, PortraitData mod, Workspace files, ChangeSet changeSet)
            throws IOException {
        Set<String> keptTextures = new LinkedHashSet<>();
        for (Path file : files.rules()) {
            for (ParadoxNode portraits : ParadoxParser.parseText(files.text(file))
                    .childrenByKey("portraits")) {
                for (ParadoxNode portrait : portraits.children()) {
                    String texture = portrait.valueOf("texturefile");
                    if (texture != null) {
                        keptTextures.add(texture);
                    }
                }
            }
        }
        int pictures = 0;
        for (String name : removed) {
            String texture = mod.textures.get(name);
            if (texture == null || keptTextures.contains(texture)) {
                continue;
            }
            Path image = modDir.resolve(texture).normalize();
            if (!image.startsWith(modDir.normalize()) || !Files.isRegularFile(image)) {
                continue;                                   // путь наружу мода не наше дело
            }
            files.delete(image);
            pictures++;
        }
        changeSet.note("Портретов снято: " + removed.size() + ", картинок удалено: " + pictures);
    }

    /** Имена, на которые ссылаются оставшиеся группы и наборы — уже после правок. */
    private Set<String> stillUsed(Workspace files) throws IOException {
        Set<String> used = new LinkedHashSet<>();
        for (Path file : files.rules()) {
            for (ParadoxNode groups : ParadoxParser.parseText(files.text(file))
                    .childrenByKey("portrait_groups")) {
                for (ParadoxNode group : groups.children()) {
                    collect(group, used);
                }
            }
        }
        for (Path file : files.sets()) {
            for (ParadoxNode set : ParadoxParser.parseText(files.text(file)).children()) {
                collect(set, used);
            }
        }
        return used;
    }

    /** Все имена внутри блока: и списки, и {@code default = имя}. */
    private static void collect(ParadoxNode node, Set<String> into) {
        String main = node.valueOf("default");
        if (main != null) {
            into.add(main);
        }
        for (ParadoxNode child : node.children()) {
            if (child.key() == null && child.scalar() != null) {
                into.add(child.scalar());
            }
            if (child.isBlock()) {
                collect(child, into);
            }
        }
    }

    /** Что из найденного снимаем: весь список или только отмеченное. */
    private Set<String> chosen(Set<String> ours, List<String> only, String target,
                               ChangeSet changeSet) {
        if (ours.isEmpty()) {
            changeSet.note("У цели " + target + " нет портретов мода — очищать нечего");
            return Set.of();
        }
        if (only == null || only.isEmpty()) {
            return new LinkedHashSet<>(ours);
        }
        Set<String> going = new LinkedHashSet<>(ours);
        going.retainAll(only);
        if (going.isEmpty()) {
            changeSet.note("Ни одного из отмеченных портретов у цели " + target + " нет");
        }
        return going;
    }

    private static ParadoxNode group(String text, String slot) throws IOException {
        for (ParadoxNode groups : ParadoxParser.parseText(text).childrenByKey("portrait_groups")) {
            ParadoxNode group = groups.firstByKey(slot);
            if (group != null) {
                return group;
            }
        }
        return null;
    }

    /** Одиночные значения внутри блока и его вложенных блоков — то есть имена в списках. */
    private static Set<String> names(ParadoxNode node) {
        Set<String> found = new LinkedHashSet<>();
        for (ParadoxNode child : node.children()) {
            if (child.key() == null && child.scalar() != null) {
                found.add(child.scalar());
            }
            if (child.isBlock()) {
                found.addAll(names(child));
            }
        }
        return found;
    }

    /**
     * Файлы мода и их текст по ходу правки.
     * <p>
     * Правок в один файл приходит несколько — группа слота, объявления, соседняя цель, — и каждая
     * следующая должна ложиться на предыдущую, а не на то, что лежит на диске. Поэтому текст
     * читается один раз и живёт здесь до самого плана.
     */
    private final class Workspace {
        private final Map<Path, String> texts = new LinkedHashMap<>();
        private final Map<Path, String> edited = new LinkedHashMap<>();
        private final Set<Path> images = new LinkedHashSet<>();
        private List<Path> rules;
        private List<Path> sets;
        private List<Path> categories;
        private List<Path> localisation;

        private List<Path> rules() throws IOException {
            if (rules == null) {
                rules = txt(modDir.resolve(PortraitScanner.PORTRAITS_DIR));
            }
            return rules;
        }

        private List<Path> sets() throws IOException {
            if (sets == null) {
                sets = txt(modDir.resolve(PortraitScanner.PORTRAIT_SETS_DIR));
            }
            return sets;
        }

        private List<Path> categories() throws IOException {
            if (categories == null) {
                categories = txt(modDir.resolve(PortraitScanner.PORTRAIT_CATEGORIES_DIR));
            }
            return categories;
        }

        /** Языков десять, и каждый лежит своей папкой — обходим дерево целиком. */
        private List<Path> localisation() throws IOException {
            if (localisation != null) {
                return localisation;
            }
            localisation = new ArrayList<>();
            Path root = modDir.resolve("localisation");
            if (Files.isDirectory(root)) {
                try (Stream<Path> walk = Files.walk(root)) {
                    walk.filter(Files::isRegularFile)
                            .filter(path -> path.getFileName().toString().endsWith(".yml"))
                            .sorted()
                            .forEach(localisation::add);
                }
            }
            return localisation;
        }

        private String text(Path file) throws IOException {
            String text = texts.get(file);
            if (text == null) {
                text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                texts.put(file, text);
            }
            return text;
        }

        private void put(Path file, String text) {
            texts.put(file, text);
            edited.put(file, text);
        }

        private void delete(Path image) {
            images.add(image);
        }

        /**
         * Правки в план. Файл, где после чистки не осталось ничего, кроме комментариев, удаляется:
         * иначе мод зарастает пустыми {@code portraits = { }} от каждой снятой цели.
         */
        private void emit(ChangeSet changeSet) throws IOException {
            for (Path image : images) {
                changeSet.add(Change.delete(image));
            }
            for (Map.Entry<Path, String> entry : edited.entrySet()) {
                Path file = entry.getKey();
                String text = entry.getValue();
                changeSet.add(blank(file, text) ? Change.delete(file) : Change.text(file, text));
            }
        }

        /** Пусто ли: у скрипта — ни одного непустого блока, у локализации — ни одной строки ключа. */
        private boolean blank(Path file, String text) throws IOException {
            if (file.getFileName().toString().endsWith(".yml")) {
                for (String line : text.split("\n", -1)) {
                    String trimmed = line.trim().replace("﻿", "");
                    if (!trimmed.isEmpty() && !trimmed.startsWith("#") && !trimmed.startsWith("l_")) {
                        return false;
                    }
                }
                return true;
            }
            for (ParadoxNode node : ParadoxParser.parseText(text).children()) {
                if (!node.isBlock() || !node.children().isEmpty()) {
                    return false;
                }
            }
            return true;
        }

        private List<Path> txt(Path dir) throws IOException {
            List<Path> found = new ArrayList<>();
            if (!Files.isDirectory(dir)) {
                return found;
            }
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.txt")) {
                for (Path path : stream) {
                    found.add(path);
                }
            }
            found.sort(Comparator.comparing(Path::getFileName));
            return found;
        }
    }
}
