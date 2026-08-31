package org.stellaris.portraitstudio.core;

import org.stellaris.portraitstudio.core.paradox.ParadoxNode;
import org.stellaris.portraitstudio.core.paradox.ParadoxParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Читает портретные базы игры или мода. Ничего не печатает и ничего не пишет на диск.
 */
public class PortraitScanner {
    public static final String PORTRAIT_SETS_DIR = "common/portrait_sets";
    public static final String PORTRAITS_DIR = "gfx/portraits/portraits";
    public static final String PORTRAIT_CATEGORIES_DIR = "common/portrait_categories";
    public static final String ASSET_SELECTORS_DIR = "gfx/portraits/asset_selectors";
    public static final String SPECIES_CLASSES_DIR = "common/species_classes";
    public static final String SPECIES_NAMES_DIR = "common/species_names";

    private static final Pattern TEXTURE_PATH = Pattern.compile("\"([^\"]+\\.dds)\"");

    /** Где скрипты задают портрет по имени: прескриптованные империи, инициализаторы, события. */
    private static final List<String> SCRIPT_DIRS =
            Arrays.asList("common", "events", "prescripted_countries");
    private static final Pattern PORTRAIT_CALL =
            Pattern.compile("portrait\\s*=\\s*\"?([A-Za-z0-9_]+)\"?");

    /**
     * Ключи блоков, внутри которых перечислены имена портретов набора.
     * <p>
     * {@code uplifted_portraits} сюда не входит намеренно. Это не слоты набора, а портреты, которые
     * вид получит ПОСЛЕ возвышения, и берутся они из основного набора: у {@code pre_fungoids} там
     * стоят {@code fun9} и {@code fun13}, принадлежащие {@code fungoids}. Проверено по игре: во всех
     * одиннадцати пре-космических наборах эти списки не пересекаются с собственными портретами, то
     * есть считать их слотами — значит удвоить набор чужими именами и позвать мододела закрыть их
     * дважды, затерев основной набор. А вот {@code non_randomized_portraits} и
     * {@code non_pre_ftl_portraits} остаются: это ограничения на уже перечисленные имена, и в ваниле
     * они целиком лежат внутри {@code portraits}.
     */
    private static final Set<String> SLOT_LIST_KEYS = new LinkedHashSet<>(Arrays.asList(
            "portraits", "non_randomized_portraits", "non_pre_ftl_portraits"));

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
                PortraitSet set = new PortraitSet(node.key(), node.valueOf("species_class"), file);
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

    /**
     * Наборы, которые игрок видит в конструкторе империи. Всё остальное из portrait_sets —
     * мародёры, анклавы, недоразвитые виды — ему недоступно, и мерить по ним нечего.
     */
    public static Set<String> readPlayableSets(Path root) throws IOException {
        Set<String> playable = new LinkedHashSet<>();
        Path dir = root.resolve(PORTRAIT_CATEGORIES_DIR);
        if (!Files.isDirectory(dir)) {
            return playable;
        }
        for (Path file : listTxt(dir)) {
            for (ParadoxNode category : ParadoxParser.parse(file).children()) {
                ParadoxNode sets = category.firstByKey("sets");
                if (sets == null) {
                    continue;
                }
                for (ParadoxNode entry : sets.children()) {
                    if (entry.key() == null && entry.scalar() != null) {
                        playable.add(entry.scalar());
                    }
                }
            }
        }
        return playable;
    }

    /**
     * Сколько нарядов в каждом наборе одежды: селектор — это скрипт, который выдаёт текстуру
     * костюма по роли персонажа, и число разных текстур в нём и есть число обликов одной модели.
     */
    public static Map<String, Integer> readOutfitCounts(Path root) throws IOException {
        Map<String, Integer> counts = new LinkedHashMap<>();
        Path dir = root.resolve(ASSET_SELECTORS_DIR);
        if (!Files.isDirectory(dir)) {
            return counts;
        }
        for (Path file : listTxt(dir)) {
            String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            Set<String> textures = new LinkedHashSet<>();
            Matcher matcher = TEXTURE_PATH.matcher(text);
            while (matcher.find()) {
                textures.add(matcher.group(1));
            }
            String name = file.getFileName().toString().replaceFirst("\\.txt$", "");
            counts.put(name, textures.size());
        }
        return counts;
    }

    /**
     * Классы видов, объявленные здесь: MAM, LITHOID и всё, что мод завёл сам.
     *
     * @return имя класса -> файл, где он объявлен
     */
    public static Map<String, Path> readSpeciesClasses(Path root) throws IOException {
        return topLevelBlocks(root, SPECIES_CLASSES_DIR);
    }

    /**
     * Классы, для которых заданы имена видов.
     * <p>
     * Мелочь, от которой игра падает. Падшие империи и анклавы создаются с {@code name = random}:
     * движок идёт за именем в {@code common/species_names} по классу вида — и, не найдя списка,
     * роняет игру при генерации галактики. В логе перед вылетом остаётся одна строка:
     * «Missing species names for species class». Проверено на живом моде 30.08.2026.
     */
    public static Set<String> readNamedSpeciesClasses(Path root) throws IOException {
        return topLevelBlocks(root, SPECIES_NAMES_DIR).keySet();
    }

    /**
     * Объявления верхнего уровня в папке: имя блока -> файл. По ним видно, что мод объявляет
     * второй раз следом за игрой — такие повторы движок отбрасывает и пишет «already exists».
     */
    public static Map<String, Path> topLevelBlocks(Path root, String dir) throws IOException {
        Map<String, Path> found = new LinkedHashMap<>();
        Path folder = root.resolve(dir);
        if (!Files.isDirectory(folder)) {
            return found;
        }
        for (Path file : listTxt(folder)) {
            for (ParadoxNode node : ParadoxParser.parse(file).children()) {
                if (node.isBlock() && node.key() != null) {
                    found.putIfAbsent(node.key(), file);
                }
            }
        }
        return found;
    }

    /**
     * Имена портретов, которые скрипты зовут напрямую — мимо слотов и наборов. Так устроены
     * прескриптованные империи, мародёры и события: {@code portrait = human_female_05}.
     *
     * @return имя портрета -> файл, где оно встретилось первым
     */
    public static Map<String, String> readScriptedPortraits(Path root) throws IOException {
        Map<String, String> called = new LinkedHashMap<>();
        for (String dir : SCRIPT_DIRS) {
            Path start = root.resolve(dir);
            if (!Files.isDirectory(start)) {
                continue;
            }
            List<Path> files = new ArrayList<>();
            try (Stream<Path> walk = Files.walk(start)) {
                walk.filter(Files::isRegularFile)
                        .filter(path -> path.getFileName().toString().endsWith(".txt"))
                        .forEach(files::add);
            }
            for (Path file : files) {
                // кодировки в файлах игры разные, но нам нужны только имена из латиницы
                String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                Matcher matcher = PORTRAIT_CALL.matcher(text);
                while (matcher.find()) {
                    called.putIfAbsent(matcher.group(1), root.relativize(file).toString().replace('\\', '/'));
                }
            }
        }
        return called;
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
                    data.declaredIn.put(portrait.key(), file);
                    if (portrait.valueOf("entity") != null) {
                        data.entities.add(portrait.key());
                        data.models.add(portrait.valueOf("entity"));
                    }
                    String clothes = portrait.valueOf("clothes_selector");
                    if (clothes != null && !clothes.equals("no_texture")) {
                        data.outfits.add(clothes);
                        data.clothesOf.put(portrait.key(), clothes);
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
                    data.groupFiles.put(group.key(), file);
                    if (group.valueOf("default") != null) {
                        data.groupDefaults.put(group.key(), group.valueOf("default"));
                    }
                    if (usesAdd(group)) {
                        data.groupsUsingAdd.add(group.key());
                    }
                    Set<String> portraits = new LinkedHashSet<>();
                    collectReferences(group, portraits);
                    // группы одного имени из разных файлов игра складывает, а не заменяет:
                    // мод обычно объявляет слот в одном файле и дополняет в другом
                    data.groupPortraits.computeIfAbsent(group.key(), key -> new LinkedHashSet<>())
                            .addAll(portraits);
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
            boolean adds = false;
            boolean clears = false;
            for (ParadoxNode block : context.children()) {
                if (block.firstByKey("portraits") == null) {
                    continue;
                }
                adds |= "add".equals(block.key());
                clears |= "set".equals(block.key());
            }
            // add после set — обычное дело: set вытеснил ваниль, add дописал остальное своё
            if (adds && !clears) {
                return true;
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
