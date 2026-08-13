package org.stellaris.portraitstudio.core;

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
    /** Имя портрета -> путь к картинке относительно корня мода. */
    public final Map<String, String> textures = new LinkedHashMap<>();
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
        textures.putAll(other.textures);
        groupPortraits.putAll(other.groupPortraits);
        groupDefaults.putAll(other.groupDefaults);
        referenced.addAll(other.referenced);
        groupsUsingAdd.addAll(other.groupsUsingAdd);
        brokenTextures.addAll(other.brokenTextures);
    }
}
