package org.stellaris.portraitstudio.core.ops;

import org.stellaris.portraitstudio.core.PortraitData;
import org.stellaris.portraitstudio.core.PortraitScanner;
import org.stellaris.portraitstudio.core.PortraitSet;
import org.stellaris.portraitstudio.core.img.Images;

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

/**
 * Раскладывает картинки мода так, как они на самом деле работают в игре:
 * {@code gfx/models/portraits/<КЛАСС>/<набор>/<слот>/картинка.png}.
 * <p>
 * Авторские папки говорят о замысле — «неко», «волки», — но ничего не говорят о том, куда портрет
 * попадает: одна папка нередко растекается по нескольким слотам, а иногда и по разным наборам.
 * После перекладки дерево совпадает с тем, что видит игрок.
 * <p>
 * Картинку, работающую в нескольких местах, копировать не станем: она ложится в слот, где стоит
 * вместе с большинством своих соседей, а остальные слоты ссылаются на неё через тот же путь.
 */
public class Reorganizer {
    /** Куда складывать то, что не попало ни в один слот: подмены ванильных имён и забытые файлы. */
    static final String UNSLOTTED = "_unslotted";

    private final Path gameDir;
    private final Path modDir;

    public Reorganizer(Path gameDir, Path modDir) {
        this.gameDir = gameDir;
        this.modDir = modDir;
    }

    public ChangeSet plan() throws IOException {
        ChangeSet changeSet = new ChangeSet("Перекладка картинок по классам, наборам и слотам");
        PortraitData mod = PortraitScanner.readPortraits(modDir);
        // Класс вида нередко называется как ванильная папка портретов: AQUATIC против aquatic.
        // Windows их не различает, а движок различает — и регистрирует ванильные текстуры дважды.
        // Такие имена обходим стороной, см. FolderClashFixer.
        Set<String> vanillaFolders = folderNames(gameDir);

        Map<String, PortraitSet> setOfSlot = new LinkedHashMap<>();
        for (PortraitSet set : PortraitScanner.readPortraitSets(gameDir)) {
            for (String slot : set.slots()) {
                setOfSlot.putIfAbsent(slot, set);
            }
        }
        for (PortraitSet set : PortraitScanner.readPortraitSets(modDir)) {
            for (String slot : set.slots()) {
                setOfSlot.putIfAbsent(slot, set);
            }
        }

        // слот -> его портреты, и сразу размер слота: по нему выбираем основное место картинки
        Map<String, Set<String>> slotPortraits = new LinkedHashMap<>();
        for (String slot : setOfSlot.keySet()) {
            Set<String> names = new LinkedHashSet<>(mod.portraitsOf(slot));
            if (mod.textures.containsKey(slot)) {
                names.add(slot);
            }
            names.removeIf(name -> !mod.textures.containsKey(name));
            if (!names.isEmpty()) {
                slotPortraits.put(slot, names);
            }
        }

        Map<String, String> moves = new LinkedHashMap<>();   // старый путь -> новый
        Set<String> taken = new LinkedHashSet<>();
        for (Map.Entry<String, String> portrait : mod.textures.entrySet()) {
            String name = portrait.getKey();
            String texture = portrait.getValue().replace('\\', '/');
            String home = homeSlot(name, slotPortraits);
            String folder;
            if (home == null) {
                folder = UNSLOTTED + "/" + folderOf(texture);
            } else {
                PortraitSet set = setOfSlot.get(home);
                folder = safeClass(speciesClass(set), vanillaFolders) + "/" + set.name() + "/" + home;
            }
            String file = texture.substring(texture.lastIndexOf('/') + 1);
            String target = "gfx/models/portraits/" + folder + "/" + file;
            // имена файлов из разных авторских папок могут совпасть — тогда добавим папку в имя
            if (!target.equals(texture) && taken.contains(target)) {
                target = "gfx/models/portraits/" + folder + "/" + folderOf(texture) + "_" + file;
            }
            taken.add(target);
            if (!target.equals(texture)) {
                moves.put(texture, target);
            }
        }
        if (moves.isEmpty()) {
            changeSet.note("Картинки уже разложены по классам и наборам");
            return changeSet;
        }

        for (Path file : rulesFiles()) {
            String before = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            String after = before;
            for (Map.Entry<String, String> move : moves.entrySet()) {
                after = after.replace(move.getKey(), move.getValue());
            }
            if (!after.equals(before)) {
                changeSet.add(Change.text(file, after));
            }
        }
        for (Map.Entry<String, String> move : moves.entrySet()) {
            Path from = modDir.resolve(move.getKey());
            if (!Files.isRegularFile(from)) {
                continue;                                // ссылка в никуда — её ловит отдельная проверка
            }
            changeSet.add(Change.image(modDir.resolve(move.getValue()), from, 0));
            changeSet.add(Change.delete(from));
        }

        Set<String> folders = new LinkedHashSet<>();
        moves.values().forEach(target -> folders.add(target.substring(0, target.lastIndexOf('/'))));
        changeSet.note("Картинок переложено: " + moves.size());
        changeSet.note("Папок получится: " + folders.size());
        long unslotted = folders.stream().filter(folder -> folder.contains(UNSLOTTED)).count();
        if (unslotted > 0) {
            changeSet.note("Вне слотов, в " + UNSLOTTED + ": " + unslotted + " папок — это подмены "
                    + "ванильных имён, их зовут скрипты, а не набор");
        }
        return changeSet;
    }

    /**
     * Слот, который считаем домом портрета: тот, где вместе с ним стоит больше всего соседей.
     * Портрет из нескольких слотов ложится в самый населённый — там он «в основном составе».
     */
    private static String homeSlot(String name, Map<String, Set<String>> slotPortraits) {
        List<String> homes = new ArrayList<>();
        for (Map.Entry<String, Set<String>> slot : slotPortraits.entrySet()) {
            if (slot.getValue().contains(name)) {
                homes.add(slot.getKey());
            }
        }
        if (homes.isEmpty()) {
            return null;
        }
        homes.sort(Comparator
                .comparingInt((String slot) -> slotPortraits.get(slot).size()).reversed()
                .thenComparing(Comparator.naturalOrder()));
        return homes.get(0);
    }

    /** Имя папки класса, которое движок не спутает с ванильной папкой. */
    private static String safeClass(String name, Set<String> vanillaFolders) {
        for (String folder : vanillaFolders) {
            if (!folder.equals(name) && folder.equalsIgnoreCase(name)) {
                return "_" + name;
            }
        }
        return name;
    }

    private static Set<String> folderNames(Path root) throws IOException {
        Set<String> names = new LinkedHashSet<>();
        Path dir = root.resolve("gfx/models/portraits");
        if (!Files.isDirectory(dir)) {
            return names;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path path : stream) {
                if (Files.isDirectory(path)) {
                    names.add(path.getFileName().toString());
                }
            }
        }
        return names;
    }

    private static String speciesClass(PortraitSet set) {
        String name = set.speciesClass();
        return name == null || name.isEmpty() ? "OTHER" : name;
    }

    private static String folderOf(String texture) {
        String[] parts = texture.split("/");
        return parts.length >= 2 ? parts[parts.length - 2] : "other";
    }

    private List<Path> rulesFiles() throws IOException {
        List<Path> files = new ArrayList<>();
        Path dir = modDir.resolve(PortraitScanner.PORTRAITS_DIR);
        if (!Files.isDirectory(dir)) {
            return files;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.txt")) {
            stream.forEach(files::add);
        }
        return files;
    }
}
