package org.stellaris.portraitstudio.core.ops;

import org.stellaris.portraitstudio.core.PortraitData;
import org.stellaris.portraitstudio.core.PortraitScanner;
import org.stellaris.portraitstudio.core.PortraitSet;
import org.stellaris.portraitstudio.core.img.Images;
import org.stellaris.portraitstudio.core.paradox.ParadoxEdit;
import org.stellaris.portraitstudio.core.paradox.ParadoxNode;
import org.stellaris.portraitstudio.core.paradox.ParadoxParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Дополняет то, что мод уже написал, вместо того чтобы писать это заново.
 * <p>
 * Импорт ({@link PortraitSetImporter}) всегда начинает с чистого листа: нумерует картинки с нуля и
 * отдаёт файл целиком. Для набора, который делали руками и давно, это значит потерять работу.
 * Здесь наоборот: прежние имена читаются и остаются на местах, нумерация продолжается с первого
 * свободного номера, а новые строки дописываются в тот же файл, где лежат старые.
 * <p>
 * Целей у дополнения две, и различаются они не вопросом к пользователю, а тем, что найдено в моде:
 * <ul>
 *     <li>уже закрытый модом <b>ванильный слот</b> — новые имена уходят в {@code add} его группы.
 *     Слотов не прибавляется: разнообразнее становятся лица населения и лидеров, а выбор на экране
 *     создания империи прежний — там вариантов ровно столько, сколько слотов у набора;</li>
 *     <li><b>свой набор мода</b> — новые имена дописываются в его {@code portraits}, и вот там
 *     вариантов при создании империи становится больше.</li>
 * </ul>
 */
public class PortraitSetAppender {
    /** Имя вида {@code neko_07}: по нему и продолжается нумерация. */
    private static final Pattern NUMBERED = Pattern.compile("(.+)_(\\d+)");
    private static final String GFX_ROOT = "gfx/models/portraits/";

    private final Path gameDir;
    private final Path modDir;
    private final String filePrefix;

    public PortraitSetAppender(Path gameDir, Path modDir, String filePrefix) {
        this.gameDir = gameDir;
        this.modDir = modDir;
        this.filePrefix = filePrefix;
    }

    /**
     * @param target имя набора мода или имя ванильного слота — какое из двух, решает мод
     * @param only   имена файлов, которые брать; пустой список — вся папка
     */
    public ChangeSet plan(Path sourceDir, List<String> only, String target) throws IOException {
        return plan(sourceDir, only, target, null);
    }

    /**
     * @param main что помечено главным: имя файла из папки или имя уже лежащего портрета. У слота
     *             это меняет {@code default}, у своего набора — ставит имя первым в списке
     */
    public ChangeSet plan(Path sourceDir, List<String> only, String target, String main)
            throws IOException {
        String name = target == null ? "" : target.trim();
        ChangeSet changeSet = new ChangeSet("Дополнение " + name);
        if (name.isEmpty()) {
            return changeSet.note("Не выбрано, что дополнять");
        }
        PortraitData mod = PortraitScanner.readPortraits(modDir);
        for (PortraitSet set : PortraitScanner.readPortraitSets(modDir)) {
            if (set.name().equals(name)) {
                return planSet(sourceDir, only, set, mod, changeSet, main);
            }
        }
        return planSlot(sourceDir, only, name, mod, changeSet, main);
    }

    /**
     * Имя портрета, помеченного главным: либо новый — по имени файла, либо уже лежащий в моде.
     * Не нашлось — говорим прямо, а не подставляем молча другой.
     */
    private static String mainOf(List<Path> images, List<String> names, List<String> existing,
                                 String main, ChangeSet changeSet) {
        if (main == null || main.isBlank()) {
            return null;
        }
        for (int i = 0; i < images.size(); i++) {
            if (images.get(i).getFileName().toString().equals(main)) {
                return names.get(i);
            }
        }
        if (existing.contains(main)) {
            return main;                                    // отметили тот, что уже лежит в моде
        }
        changeSet.note("Помеченный главным " + main + " не найден среди добавляемых и лежащих — "
                + "главный остаётся прежним");
        return null;
    }

    /**
     * Дополнение ванильного слота, который мод уже перехватил: прежняя группа не переписывается, к
     * ней дописывается {@code add} — в том же файле, где стоит её {@code set}. Списки применяются в
     * порядке загрузки файлов, поэтому запись в соседний файл зависела бы от алфавита имён.
     */
    private ChangeSet planSlot(Path sourceDir, List<String> only, String slot, PortraitData mod,
                               ChangeSet changeSet, String main) throws IOException {
        if (!mod.covers(slot)) {
            return changeSet.note("Слот " + slot
                    + " мод ещё не закрывал — его надо импортировать, а не дополнять");
        }
        List<String> existing = new ArrayList<>(mod.portraitsOf(slot));
        if (existing.isEmpty() && mod.textures.containsKey(slot)) {
            existing.add(slot);                     // старая подмена картинкой прямо по имени слота
        }
        Naming naming = naming(existing, mod, slot);
        List<Path> images = chosen(sourceDir, only, changeSet);
        if (images.isEmpty()) {
            return changeSet;
        }
        List<String> names = newNames(naming, images.size(), mod);
        if (names.isEmpty()) {
            return changeSet.note("Имя " + naming.base + "_" + String.format(Locale.ROOT, "%02d", naming.next)
                    + " в моде уже занято: дополнение остановлено, чтобы не затереть прежний портрет");
        }

        List<Change> edits = new ArrayList<>();
        Path groupFile = mod.groupFiles.get(slot);
        List<String> all = new ArrayList<>(existing);
        all.addAll(names);
        String chief = mainOf(images, names, existing, main, changeSet);
        if (groupFile == null) {
            // слот закрыт подменой texturefile, группы у него нет — пишем её своим файлом
            StringBuilder text = new StringBuilder();
            text.append("# Дополнение слота ").append(slot).append(": прежняя картинка осталась.\n");
            text.append("# Сгенерировано Stellaris Portrait Studio.\n");
            declarations(text, names, naming.gfxDir);
            text.append("portrait_groups = {\n");
            GroupWriter.group(text, slot, all, vanillaCount(slot), "", chief);
            text.append("}\n");
            edits.add(Change.text(modDir.resolve(PortraitScanner.PORTRAITS_DIR)
                    .resolve(filePrefix + naming.base + ".txt"), text.toString()));
        } else {
            String grouped = appendToGroup(read(groupFile), slot, names);
            if (grouped == null) {
                return changeSet.note("В файле " + groupFile.getFileName() + " не нашлась группа "
                        + slot + " — дополнить нечего");
            }
            if (chief != null) {
                // главный портрет слота — это его default, других рычагов у слота нет
                String withMain = ParadoxEdit.replaceValue(grouped,
                        List.of("portrait_groups", slot), "default", chief);
                if (withMain != null) {
                    grouped = withMain;
                    changeSet.note("Главным у слота " + slot + " станет " + chief);
                } else {
                    changeSet.note("У группы " + slot + " нет строки default — главного не меняем");
                }
            }
            edits.addAll(declare(grouped, groupFile, names, naming.gfxDir));
        }

        addImages(changeSet, images, names, naming.gfxDir);
        edits.forEach(changeSet::add);
        changeSet.note(images.size() + " картинок приведены к высоте " + Images.PORTRAIT_HEIGHT + " px");
        changeSet.note("Слот " + slot + ": было портретов " + existing.size() + ", станет " + all.size());
        changeSet.note("Прежние остаются на месте, новые продолжают нумерацию с " + names.get(0));
        changeSet.note("У населения и лидеров станет больше лиц; выбор при создании империи "
                + "не изменится — там вариантов столько, сколько слотов у набора");
        return changeSet;
    }

    /** Дополнение своего набора мода: новые имена дописываются в его {@code portraits}. */
    private ChangeSet planSet(Path sourceDir, List<String> only, PortraitSet set, PortraitData mod,
                              ChangeSet changeSet, String main) throws IOException {
        if (set.file() == null) {
            return changeSet.note("Не нашёлся файл набора " + set.name());
        }
        List<String> existing = declaredPortraits(set.file(), set.name());
        Naming naming = naming(existing, mod, set.name());
        List<Path> images = chosen(sourceDir, only, changeSet);
        if (images.isEmpty()) {
            return changeSet;
        }
        List<String> names = newNames(naming, images.size(), mod);
        if (names.isEmpty()) {
            return changeSet.note("Имя " + naming.base + "_" + String.format(Locale.ROOT, "%02d", naming.next)
                    + " в моде уже занято: дополнение остановлено, чтобы не затереть прежний портрет");
        }

        String chief = mainOf(images, names, existing, main, changeSet);
        List<String> quoted = new ArrayList<>();
        for (String name : names) {
            if (!name.equals(chief)) {
                quoted.add("\"" + name + "\"");
            }
        }
        String setText = read(set.file());
        if (!quoted.isEmpty()) {
            setText = ParadoxEdit.appendToBlock(setText, List.of(set.name(), "portraits"), quoted);
        }
        if (setText != null && chief != null && names.contains(chief)) {
            // порядок имён в наборе игра прямо называет порядком в интерфейсе: главный идёт первым
            setText = ParadoxEdit.prependToBlock(setText, List.of(set.name(), "portraits"),
                    List.of("\"" + chief + "\""));
            changeSet.note("Главным в наборе станет " + chief + ": он встанет первым в списке");
        } else if (chief != null) {
            changeSet.note("Портрет " + chief + " уже в наборе; его место в списке не меняем — "
                    + "перестановка чужих строк здесь не делается");
        }
        if (setText == null) {
            return changeSet.note("У набора " + set.name() + " в файле " + set.file().getFileName()
                    + " не нашёлся список portraits");
        }

        List<Change> edits = new ArrayList<>();
        Path declareIn = declarationFile(existing, mod, naming.base);
        if (Files.exists(declareIn)) {
            edits.addAll(declare(read(declareIn), declareIn, names, naming.gfxDir));
        } else {
            StringBuilder fresh = new StringBuilder();
            fresh.append("# Дополнение набора ").append(set.name()).append(".\n");
            fresh.append("# Сгенерировано Stellaris Portrait Studio.\n");
            declarations(fresh, names, naming.gfxDir);
            edits.add(Change.text(declareIn, fresh.toString()));
        }
        edits.add(Change.text(set.file(), setText));

        addImages(changeSet, images, names, naming.gfxDir);
        edits.forEach(changeSet::add);
        changeSet.note(images.size() + " картинок приведены к высоте " + Images.PORTRAIT_HEIGHT + " px");
        changeSet.note("Набор " + set.name() + ": было портретов " + existing.size()
                + ", станет " + (existing.size() + names.size()));
        changeSet.note("Прежние остаются на месте, новые продолжают нумерацию с " + names.get(0));
        changeSet.note("В конструкторе империи у набора появятся новые варианты");
        return changeSet;
    }

    /** Куда дописывать объявления: в тот же файл, где объявлены прежние портреты набора. */
    private Path declarationFile(List<String> existing, PortraitData mod, String base) {
        for (String name : existing) {
            Path file = mod.declaredIn.get(name);
            if (file != null) {
                return file;
            }
        }
        return modDir.resolve(PortraitScanner.PORTRAITS_DIR).resolve(filePrefix + base + ".txt");
    }

    /**
     * Объявления новых портретов в уже существующем файле. Если блока {@code portraits} в нём нет,
     * объявления уходят соседним файлом: имена уникальны, и порядок загрузки на них не влияет.
     *
     * @param text текст файла, возможно уже с правкой группы
     */
    private List<Change> declare(String text, Path file, List<String> names, String gfxDir) {
        List<String> lines = new ArrayList<>();
        for (String name : names) {
            lines.add(declaration(name, gfxDir));
        }
        String updated = ParadoxEdit.appendToBlock(text, List.of("portraits"), lines);
        if (updated != null) {
            return List.of(Change.text(file, updated));
        }
        StringBuilder fresh = new StringBuilder();
        fresh.append("# Объявления дополнения: в ").append(file.getFileName())
                .append(" списка portraits нет.\n");
        fresh.append("# Сгенерировано Stellaris Portrait Studio.\n");
        declarations(fresh, names, gfxDir);
        List<Change> changes = new ArrayList<>();
        changes.add(Change.text(file, text));
        changes.add(Change.text(file.resolveSibling(filePrefix + "add_" + file.getFileName()),
                fresh.toString()));
        return changes;
    }

    /** Дописывает {@code add} в каждый контекст группы; контекстов нет — заводит их. */
    private String appendToGroup(String text, String slot, List<String> names) throws IOException {
        String line = "add = { portraits = { " + String.join(" ", names) + " } }";
        List<String> contexts = contextsOf(text, slot);
        if (contexts.isEmpty()) {
            List<String> lines = new ArrayList<>();
            for (String context : GroupWriter.CONTEXTS) {
                lines.add(context + " = { " + line + " }");
            }
            return ParadoxEdit.appendToBlock(text, List.of("portrait_groups", slot), lines);
        }
        String updated = text;
        for (String context : contexts) {
            String next = ParadoxEdit.appendToBlock(updated,
                    List.of("portrait_groups", slot, context), List.of(line));
            if (next != null) {
                updated = next;
            }
        }
        return updated;
    }

    /** Контексты, в которых мод уже задал слот: дополнять надо ровно их, а не выдумывать свои. */
    private List<String> contextsOf(String text, String slot) throws IOException {
        List<String> found = new ArrayList<>();
        for (ParadoxNode groups : ParadoxParser.parseText(text).childrenByKey("portrait_groups")) {
            ParadoxNode group = groups.firstByKey(slot);
            if (group == null) {
                continue;
            }
            for (ParadoxNode child : group.children()) {
                if (child.isBlock() && GroupWriter.CONTEXTS.contains(child.key())
                        && !found.contains(child.key())) {
                    found.add(child.key());
                }
            }
        }
        return found;
    }

    /** Имена из блока {@code portraits} набора — в том порядке, в каком их видит игрок. */
    private List<String> declaredPortraits(Path setFile, String name) throws IOException {
        List<String> names = new ArrayList<>();
        ParadoxNode set = ParadoxParser.parse(setFile).firstByKey(name);
        ParadoxNode portraits = set == null ? null : set.firstByKey("portraits");
        if (portraits == null) {
            return names;
        }
        for (ParadoxNode entry : portraits.children()) {
            if (entry.key() == null && entry.scalar() != null) {
                names.add(entry.scalar());
            }
        }
        return names;
    }

    /**
     * Имя-основа и первый свободный номер.
     * <p>
     * Основа берётся у того, что уже лежит: если в моде {@code neko_00…neko_09}, новые обязаны
     * стать {@code neko_10}. Перенумеровывать прежние нельзя — их имена зашиты в файлы правил и,
     * возможно, в чужие скрипты.
     */
    private Naming naming(List<String> existing, PortraitData mod, String fallback) {
        Map<String, Integer> bases = new LinkedHashMap<>();
        for (String name : existing) {
            Matcher matcher = NUMBERED.matcher(name);
            if (matcher.matches() && mod.textures.containsKey(name)) {
                bases.merge(matcher.group(1), 1, Integer::sum);
            }
        }
        String base = fallback;
        int best = 0;
        for (Map.Entry<String, Integer> entry : bases.entrySet()) {
            if (entry.getValue() > best) {
                best = entry.getValue();
                base = entry.getKey();
            }
        }
        int next = 0;
        // считаем по всем именам мода, а не только по этому слоту: номер занят и в соседнем наборе
        for (String name : mod.declared) {
            Matcher matcher = NUMBERED.matcher(name);
            if (matcher.matches() && matcher.group(1).equals(base)) {
                next = Math.max(next, Integer.parseInt(matcher.group(2)) + 1);
            }
        }
        return new Naming(base, next, folderOf(existing, mod, base));
    }

    /** Папка картинок берётся у прежних портретов: новые ложатся рядом, а не в соседнюю. */
    private String folderOf(List<String> existing, PortraitData mod, String base) {
        for (String name : existing) {
            String texture = mod.textures.get(name);
            if (texture == null || !name.startsWith(base)) {
                continue;
            }
            int slash = texture.lastIndexOf('/');
            if (slash > 0) {
                return texture.substring(0, slash);
            }
        }
        return GFX_ROOT + base;
    }

    /** Новые имена; столкновение с уже объявленным — отказ, а не тихая перезапись картинки. */
    private List<String> newNames(Naming naming, int count, PortraitData mod) {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String name = String.format(Locale.ROOT, "%s_%02d", naming.base, naming.next + i);
            if (mod.declared.contains(name)) {
                return List.of();
            }
            names.add(name);
        }
        return names;
    }

    private void addImages(ChangeSet changeSet, List<Path> images, List<String> names, String gfxDir) {
        for (int i = 0; i < images.size(); i++) {
            changeSet.add(Change.image(modDir.resolve(gfxDir).resolve(names.get(i) + ".png"),
                    images.get(i), Images.PORTRAIT_HEIGHT));
        }
    }

    private static void declarations(StringBuilder text, List<String> names, String gfxDir) {
        text.append("portraits = {\n");
        for (String name : names) {
            text.append("\t").append(declaration(name, gfxDir)).append("\n");
        }
        text.append("}\n");
    }

    private static String declaration(String name, String gfxDir) {
        return name + " = { texturefile = \"" + gfxDir + "/" + name + ".png\" }";
    }

    private int vanillaCount(String slot) throws IOException {
        return gameDir == null ? 1
                : SlotDistributor.vanillaCount(PortraitScanner.readPortraits(gameDir), slot);
    }

    private static String read(Path file) throws IOException {
        String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        return text.isEmpty() || text.charAt(0) != '﻿' ? text : text.substring(1);
    }

    /** Картинки папки с учётом отбора; пустой список объясняет причину в примечаниях. */
    private List<Path> chosen(Path sourceDir, List<String> only, ChangeSet changeSet) throws IOException {
        List<Path> images = Images.listImages(sourceDir);
        if (only != null && !only.isEmpty()) {
            images.removeIf(image -> !only.contains(image.getFileName().toString()));
            if (images.isEmpty()) {
                changeSet.note("Ни одного из выбранных файлов в папке нет");
            }
            return images;
        }
        if (images.isEmpty()) {
            changeSet.note("В папке нет картинок поддерживаемых форматов");
        }
        return images;
    }

    private static final class Naming {
        private final String base;
        private final int next;
        private final String gfxDir;

        private Naming(String base, int next, String gfxDir) {
            this.base = base;
            this.next = next;
            this.gfxDir = gfxDir;
        }
    }
}
