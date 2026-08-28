package org.stellaris.portraitstudio.core;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Всё, что объявлено в {@code gfx/portraits/portraits} одного источника — мода или самой игры.
 */
public class PortraitData {
    /** Объявленные portrait_groups. */
    public final Set<String> groups = new TreeSet<>();
    /** Все имена, объявленные в блоках portraits. */
    public final Set<String> declared = new TreeSet<>();
    /** Портреты, заданные 3D-моделью: подменить их картинкой через texturefile нельзя. */
    public final Set<String> entities = new TreeSet<>();
    /** Имена самих моделей: разные портреты нередко делят одну. */
    public final Set<String> models = new TreeSet<>();
    /**
     * Наборы одежды из clothes_selector. Разнообразие ванили держится на них: одна модель
     * показывается в костюме правителя, учёного или адмирала — по роли персонажа.
     */
    public final Set<String> outfits = new TreeSet<>();
    /** Портрет -> его набор одежды: по нему считается, сколько обликов даёт один слот. */
    public final Map<String, String> clothesOf = new LinkedHashMap<>();
    /** Имя портрета -> путь к картинке относительно корня мода. */
    public final Map<String, String> textures = new LinkedHashMap<>();
    /**
     * Имя портрета -> файл правил, где оно объявлено. Нужно дополнению: новые портреты дописываются
     * в тот же файл, где лежат прежние, — иначе пришлось бы гадать, какой из файлов мода главный.
     */
    public final Map<String, Path> declaredIn = new LinkedHashMap<>();
    /**
     * Группа -> файл, где она объявлена. Слот резолвится по всем файлам сразу, но дописывать
     * {@code add} надо ровно туда, где стоит {@code set}: списки применяются в порядке загрузки
     * файлов, и запись в соседний файл зависела бы от алфавита имён.
     */
    public final Map<String, Path> groupFiles = new LinkedHashMap<>();
    /** Группа -> портреты, которые она показывает. */
    public final Map<String, Set<String>> groupPortraits = new LinkedHashMap<>();
    /** Группа -> её default: именно он идёт в превью на экране создания империи. */
    public final Map<String, String> groupDefaults = new LinkedHashMap<>();
    /** Имена, на которые ссылаются списки внутри групп. */
    public final Set<String> referenced = new TreeSet<>();
    /** Группы, где список задан через add — такие дописываются к ванильным вместо замены. */
    public final Set<String> groupsUsingAdd = new TreeSet<>();
    /** texturefile, указывающие на несуществующий файл: "файл правил: портрет -> путь". */
    public final List<String> brokenTextures = new ArrayList<>();

    /** Слот закрыт, если мод объявил одноимённую группу или переопределил текстуру портрета. */
    public boolean covers(String slot) {
        return groups.contains(slot) || textures.containsKey(slot);
    }

    public Set<String> portraitsOf(String group) {
        Set<String> portraits = groupPortraits.get(group);
        return portraits == null ? new LinkedHashSet<>() : portraits;
    }

    /** Сливает данные другого источника: так учитываются мод-компаньон или зависимость. */
    public void mergeFrom(PortraitData other) {
        groups.addAll(other.groups);
        declared.addAll(other.declared);
        entities.addAll(other.entities);
        models.addAll(other.models);
        outfits.addAll(other.outfits);
        clothesOf.putAll(other.clothesOf);
        textures.putAll(other.textures);
        declaredIn.putAll(other.declaredIn);
        groupFiles.putAll(other.groupFiles);
        other.groupPortraits.forEach((group, portraits) ->
                groupPortraits.computeIfAbsent(group, key -> new LinkedHashSet<>()).addAll(portraits));
        groupDefaults.putAll(other.groupDefaults);
        referenced.addAll(other.referenced);
        groupsUsingAdd.addAll(other.groupsUsingAdd);
        brokenTextures.addAll(other.brokenTextures);
    }
}
