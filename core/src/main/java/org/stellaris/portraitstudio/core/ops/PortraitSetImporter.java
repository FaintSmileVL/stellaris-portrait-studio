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
    public ChangeSet plan(Path sourceDir, List<String> only, String setName, String slot)
            throws IOException {
        return plan(sourceDir, only, setName, slot, null);
    }

    /**
     * @param main имя файла картинки, помеченной главной: её портрет станет {@code default} слота.
     *             Пусто — как и раньше, первый файл папки
     */
    public ChangeSet plan(Path sourceDir, List<String> only, String setName, String slot, String main)
            throws IOException {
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
        GroupWriter.group(text, slot, names, vanillaCount, "", mainOf(images, names, main, changeSet));
        text.append("}\n");

        changeSet.add(Change.text(modDir.resolve(PortraitScanner.PORTRAITS_DIR)
                .resolve(filePrefix + setName + ".txt"), text.toString()));
        changeSet.note(images.size() + " картинок приведены к высоте " + Images.PORTRAIT_HEIGHT + " px");
        changeSet.note("Слот " + slot + " будет показывать этот набор");
        return changeSet;
    }

    /** Языки, на которых игра ищет названия: имя набора должно быть видно в любом из них. */
    private static final List<String> GAME_LANGUAGES = List.of("english", "braz_por", "french",
            "german", "japanese", "korean", "polish", "russian", "simp_chinese", "spanish");

    /**
     * Заводит свой набор портретов — новую расу в конструкторе империи, а не подмену ванильной.
     * <p>
     * Разница с {@link #plan} принципиальная. Замена перехватывает ванильное имя через
     * portrait_groups: слотов у игрока не прибавляется, один облик просто выглядит иначе. Здесь же
     * пишется собственный набор, и в конструкторе появляется отдельный выбор, а ваниль остаётся
     * нетронутой.
     * <p>
     * Чтобы набор был виден игроку, мало объявить портреты: его имя должно стоять в
     * portrait_categories — так сказано в шапке ванильного файла категорий. Свою категорию заводим
     * отдельной, а не дописываемся в ванильную: дописать блок нельзя, только переопределить целиком,
     * и тогда два таких мода затрут друг друга. Имя категории игра берёт из локализации, поэтому
     * строка кладётся во все языки игры — иначе на чужом языке игрок увидит сырой ключ.
     *
     * @param speciesClass класс вида, к которому набор относится: MAM, HUM, FUN и прочие из игры
     * @param title        название, которое игрок увидит в конструкторе
     */
    public ChangeSet planNewSet(Path sourceDir, List<String> only, String setName,
                                String speciesClass, String title) throws IOException {
        return planNewSet(sourceDir, only, setName, speciesClass, title, null);
    }

    /**
     * @param main имя файла картинки, помеченной главной: её имя встанет первым в списке набора,
     *             а игра показывает список именно в этом порядке
     */
    public ChangeSet planNewSet(Path sourceDir, List<String> only, String setName,
                                String speciesClass, String title, String main) throws IOException {
        String name = setName == null ? "" : setName.trim();
        ChangeSet changeSet = new ChangeSet("Новый набор " + name);
        if (name.isEmpty() || !name.matches("[a-z0-9_]+")) {
            changeSet.note("Имя набора — латиницей, цифрами и подчёркиванием: оно станет именем файлов");
            return changeSet;
        }
        if (speciesClass == null || speciesClass.isBlank()) {
            changeSet.note("Не выбран класс вида");
            return changeSet;
        }
        if (gameDir != null) {
            for (org.stellaris.portraitstudio.core.PortraitSet set
                    : PortraitScanner.readPortraitSets(gameDir)) {
                if (set.name().equals(name)) {
                    changeSet.note("Набор с таким именем уже есть в игре: " + name);
                    return changeSet;
                }
            }
        }
        // свой набор с этим именем мод уже написал: создать его заново — значит переписать
        // четыре файла с нуля и потерять всё, что в нём было. Такое делается дополнением.
        for (org.stellaris.portraitstudio.core.PortraitSet set
                : PortraitScanner.readPortraitSets(modDir)) {
            if (set.name().equals(name)) {
                changeSet.note("Набор " + name + " в моде уже есть — создавать его заново нельзя: "
                        + "прежние портреты были бы стёрты. Выберите режим «Добавить к тому, что уже есть»");
                return changeSet;
            }
        }
        List<Path> images = chosen(sourceDir, only, changeSet);
        if (images.isEmpty()) {
            return changeSet;
        }

        String gfxDir = "gfx/models/portraits/" + name;
        List<String> names = new ArrayList<>();
        for (int i = 0; i < images.size(); i++) {
            String portrait = String.format(Locale.ROOT, "%s_%02d", name, i);
            names.add(portrait);
            changeSet.add(Change.image(modDir.resolve(gfxDir).resolve(portrait + ".png"),
                    images.get(i), Images.PORTRAIT_HEIGHT));
        }

        StringBuilder portraits = new StringBuilder();
        portraits.append("# Портреты набора ").append(name).append(".\n");
        portraits.append("# Сгенерировано Stellaris Portrait Studio.\n");
        portraits.append("portraits = {\n");
        for (String portrait : names) {
            portraits.append("\t").append(portrait).append(" = { texturefile = \"")
                    .append(gfxDir).append("/").append(portrait).append(".png\" }\n");
        }
        portraits.append("}\n");
        changeSet.add(Change.text(modDir.resolve(PortraitScanner.PORTRAITS_DIR)
                .resolve(filePrefix + name + ".txt"), portraits.toString()));

        StringBuilder set = new StringBuilder();
        set.append("# Набор ").append(name).append(" — своя раса, ваниль не тронута.\n");
        set.append(name).append(" = {\n\tspecies_class = ").append(speciesClass).append("\n\n");
        set.append("\tportraits = {\n");
        // порядок имён — это порядок в интерфейсе игры, поэтому помеченный главным идёт первым;
        // нумерация картинок при этом не меняется, она задана порядком файлов в папке
        for (String portrait : listed(names, mainOf(images, names, main, changeSet))) {
            set.append("\t\t\"").append(portrait).append("\"\n");
        }
        set.append("\t}\n}\n");
        changeSet.add(Change.text(modDir.resolve(PortraitScanner.PORTRAIT_SETS_DIR)
                .resolve(filePrefix + name + ".txt"), set.toString()));

        String key = filePrefix + name;
        StringBuilder category = new StringBuilder();
        category.append("# Своя категория: дописаться в ванильную нельзя, только переопределить\n");
        category.append("# её целиком, а это поссорило бы мод с любым другим, который делает то же.\n");
        category.append(name).append("_category = {\n\tname = ").append(key).append("\n\n");
        category.append("\tsets = {\n\t\t").append(name).append("\n\t}\n}\n");
        changeSet.add(Change.text(modDir.resolve(PortraitScanner.PORTRAIT_CATEGORIES_DIR)
                .resolve(filePrefix + name + ".txt"), category.toString()));

        String shown = title == null || title.isBlank() ? name : title.trim();
        for (String language : GAME_LANGUAGES) {
            // файлы локализации Paradox читает только с BOM — без него строка молча не подхватится
            String text = "\uFEFFl_" + language + ":\n " + key + ":0 \"" + shown + "\"\n";
            changeSet.add(Change.text(modDir.resolve("localisation").resolve(language)
                    .resolve(filePrefix + name + "_l_" + language + ".yml"), text));
        }

        changeSet.note(images.size() + " картинок приведены к высоте " + Images.PORTRAIT_HEIGHT + " px");
        changeSet.note("В конструкторе империи появится набор «" + shown + "» в классе " + speciesClass);
        changeSet.note("Ванильные наборы не тронуты");
        return changeSet;
    }

    /** Порядок имён в наборе: главный впереди, остальные — в прежнем взаимном порядке. */
    private static List<String> listed(List<String> names, String main) {
        if (main == null) {
            return names;
        }
        List<String> ordered = new ArrayList<>();
        ordered.add(main);
        for (String name : names) {
            if (!name.equals(main)) {
                ordered.add(name);
            }
        }
        return ordered;
    }

    /**
     * Имя портрета, помеченного главным, — по имени файла, который отметил пользователь.
     * <p>
     * Обложки набора в Stellaris нет: главным портрет делают два рычага — {@code default} у слота
     * и место в списке набора. Оба до сих пор заполнялись первой картинкой папки, и никто об этом
     * не спрашивал. Файл, не попавший в отбор, главным стать не может — про это говорим прямо,
     * а не подставляем молча другой.
     */
    private static String mainOf(List<Path> images, List<String> names, String main,
                                 ChangeSet changeSet) {
        if (main == null || main.isBlank()) {
            return null;
        }
        for (int i = 0; i < images.size(); i++) {
            if (images.get(i).getFileName().toString().equals(main)) {
                changeSet.note("Главным будет " + names.get(i) + " (" + main + ")");
                return names.get(i);
            }
        }
        changeSet.note("Помеченный главным файл " + main
                + " не входит в выбранные — главным остаётся первый");
        return null;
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
