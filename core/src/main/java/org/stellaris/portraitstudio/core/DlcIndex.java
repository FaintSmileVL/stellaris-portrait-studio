package org.stellaris.portraitstudio.core;

import org.stellaris.portraitstudio.core.paradox.ParadoxNode;
import org.stellaris.portraitstudio.core.paradox.ParadoxParser;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Какой набор портретов из какого DLC.
 * <p>
 * Прямой записи об этом в игре нет: наборы объявлены все разом в одном ванильном файле, а папки
 * DLC содержат только звук и модели. Принадлежность видна по другому — по тому, при каком условии
 * набор вообще показывают игроку:
 * <ul>
 *     <li>у набора базовой игры есть безусловный список {@code portraits}: он доступен всем, а
 *     DLC-условия внутри него относятся к отдельным лицам (так у reptilians живут портреты из
 *     Leviathans);</li>
 *     <li>у набора из DLC безусловных портретов нет вовсе — все они лежат в
 *     {@code conditional_portraits}, и его {@code playable} называет условие;</li>
 *     <li>условие бывает прямым ({@code host_has_dlc = "Plantoids Species Pack"}) или через
 *     скриптовый триггер ({@code has_lithoids = yes}), а сам триггер объявлен в
 *     {@code common/scripted_triggers} и внутри содержит тот же host_has_dlc;</li>
 *     <li>если у набора условий нет, спрашиваем его класс вида: LITHOID и TOX закрыты своими
 *     наборами дополнений целиком.</li>
 * </ul>
 * Проверено на игре 4.4.6: из 67 наборов 30 базовых, а 37 приходят с десятью дополнениями.
 */
public final class DlcIndex {
    private static final String TRIGGERS_DIR = "common/scripted_triggers";
    private static final String SPECIES_CLASSES_DIR = "common/species_classes";
    /** Оба ключа значат «есть такое DLC»: host — у хозяина партии, local — у того, кто смотрит. */
    private static final List<String> DLC_KEYS = List.of("host_has_dlc", "local_has_dlc");

    private DlcIndex() {
    }

    /**
     * @return имя набора -> название дополнения. Наборов базовой игры в карте нет: их отсутствие
     * и означает «доступно всем»
     */
    public static Map<String, String> ofSets(Path gameDir) throws IOException {
        Map<String, String> triggers = readTriggers(gameDir);
        Map<String, String> classes = readClasses(gameDir, triggers);
        Map<String, String> sets = new LinkedHashMap<>();
        Path dir = gameDir.resolve(PortraitScanner.PORTRAIT_SETS_DIR);
        if (!Files.isDirectory(dir)) {
            return sets;
        }
        for (Path file : listTxt(dir)) {
            for (ParadoxNode set : ParadoxParser.parse(file).children()) {
                if (!set.isBlock() || set.key() == null) {
                    continue;
                }
                String dlc = dlcOf(set, triggers);
                if (dlc == null) {
                    dlc = classes.get(set.valueOf("species_class"));
                }
                if (dlc != null) {
                    sets.put(set.key(), dlc);
                }
            }
        }
        return sets;
    }

    /**
     * Условие самого набора — но только если без дополнения от набора не остаётся ничего.
     * Безусловные портреты значат, что набор виден всем, а условные внутри него — просто
     * прибавка тем, у кого дополнение есть.
     */
    private static String dlcOf(ParadoxNode set, Map<String, String> triggers) {
        ParadoxNode plain = set.firstByKey("portraits");
        if (plain != null && !plain.children().isEmpty()) {
            return null;
        }
        for (ParadoxNode block : set.childrenByKey("conditional_portraits")) {
            ParadoxNode playable = block.firstByKey("playable");
            String dlc = playable == null ? null : named(playable, triggers);
            if (dlc != null) {
                return dlc;
            }
        }
        return null;
    }

    /** Название дополнения внутри условия: прямое имя или скриптовый триггер, который его знает. */
    private static String named(ParadoxNode condition, Map<String, String> triggers) {
        for (ParadoxNode child : condition.children()) {
            if (child.isBlock()) {
                String nested = named(child, triggers);   // OR = { ... }: берём первое названное
                if (nested != null) {
                    return nested;
                }
                continue;
            }
            if (child.key() == null) {
                continue;                                 // одиночное значение списка — не условие
            }
            if (DLC_KEYS.contains(child.key())) {
                return child.scalar();
            }
            String byTrigger = triggers.get(child.key());
            if (byTrigger != null && "yes".equals(child.scalar())) {
                return byTrigger;
            }
        }
        return null;
    }

    /** Триггер -> дополнение, которое он проверяет. Триггеры без host_has_dlc сюда не попадают. */
    private static Map<String, String> readTriggers(Path gameDir) throws IOException {
        Map<String, String> triggers = new LinkedHashMap<>();
        Path dir = gameDir.resolve(TRIGGERS_DIR);
        if (!Files.isDirectory(dir)) {
            return triggers;
        }
        for (Path file : listTxt(dir)) {
            for (ParadoxNode trigger : ParadoxParser.parse(file).children()) {
                if (!trigger.isBlock() || trigger.key() == null) {
                    continue;
                }
                String dlc = firstDlc(trigger);
                // has_not_machine_age_dlc проверяет ОТСУТСТВИЕ дополнения и названию набора не
                // ровня: имя триггера — единственное, что их различает
                if (dlc != null && !trigger.key().contains("_not_")) {
                    triggers.put(trigger.key(), dlc);
                }
            }
        }
        return triggers;
    }

    /** Класс вида -> дополнение: у LITHOID и TOX условие стоит прямо в playable класса. */
    private static Map<String, String> readClasses(Path gameDir, Map<String, String> triggers)
            throws IOException {
        Map<String, String> classes = new LinkedHashMap<>();
        Path dir = gameDir.resolve(SPECIES_CLASSES_DIR);
        if (!Files.isDirectory(dir)) {
            return classes;
        }
        for (Path file : listTxt(dir)) {
            for (ParadoxNode speciesClass : ParadoxParser.parse(file).children()) {
                if (!speciesClass.isBlock() || speciesClass.key() == null) {
                    continue;
                }
                ParadoxNode playable = speciesClass.firstByKey("playable");
                String dlc = playable == null ? null : named(playable, triggers);
                if (dlc != null) {
                    classes.put(speciesClass.key(), dlc);
                }
            }
        }
        return classes;
    }

    /** Первое название дополнения где угодно внутри блока. */
    private static String firstDlc(ParadoxNode node) {
        for (ParadoxNode child : node.children()) {
            if (child.key() != null && DLC_KEYS.contains(child.key()) && child.scalar() != null) {
                return child.scalar();
            }
            if (child.isBlock()) {
                String nested = firstDlc(child);
                if (nested != null) {
                    return nested;
                }
            }
        }
        return null;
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
