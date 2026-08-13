package org.stellaris.portraitstudio.core.ops;

import org.stellaris.portraitstudio.core.PortraitData;
import org.stellaris.portraitstudio.core.PortraitScanner;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Чинит подмену ванильных портретов, заданных 3D-моделью.
 * <p>
 * Если ванильный портрет объявлен через {@code entity}, добавленный модом {@code texturefile}
 * до картинки не доходит — движок рисует модель. Перебивает такое имя только portrait_group с тем же
 * именем, поэтому картинка объявляется под алиасом, а на ванильное имя вешается группа.
 * <p>
 * Вторая половина работы — имена внутри перехваченных групп: их зовут напрямую прескриптованные
 * империи и события. Правитель UNE — это {@code human_female_05}, он не входит ни в один слот.
 */
public class OverrideGenerator {
    private static final String ALIAS_SUFFIX = "_sps";

    private final Path gameDir;
    private final Path modDir;
    private final String fileName;

    public OverrideGenerator(Path gameDir, Path modDir, String filePrefix) {
        this.gameDir = gameDir;
        this.modDir = modDir;
        this.fileName = filePrefix + "vanilla_overrides.txt";
    }

    public ChangeSet plan() throws IOException {
        // свой прошлый вывод не читаем, иначе он выглядел бы как уже сделанная работа
        PortraitData mod = PortraitScanner.readPortraits(modDir, fileName);
        PortraitData vanilla = PortraitScanner.readPortraits(gameDir);

        Map<String, String> broken = new LinkedHashMap<>();      // ванильное имя -> наша картинка

        for (Map.Entry<String, String> texture : mod.textures.entrySet()) {
            if (vanilla.entities.contains(texture.getKey()) && !mod.groups.contains(texture.getKey())) {
                broken.put(texture.getKey(), texture.getValue());
            }
        }
        int fromTextures = broken.size();

        for (Map.Entry<String, Set<String>> group : vanilla.groupPortraits.entrySet()) {
            if (!mod.groups.contains(group.getKey())) {
                continue;
            }
            List<String> ours = new ArrayList<>();
            for (String portrait : mod.portraitsOf(group.getKey())) {
                if (mod.textures.containsKey(portrait)) {
                    ours.add(mod.textures.get(portrait));
                }
            }
            if (ours.isEmpty()) {
                continue;
            }
            int index = 0;
            for (String vanillaName : group.getValue()) {
                if (!vanilla.entities.contains(vanillaName) || mod.groups.contains(vanillaName)
                        || broken.containsKey(vanillaName)) {
                    continue;
                }
                broken.put(vanillaName, ours.get(index++ % ours.size()));
            }
        }

        ChangeSet changeSet = new ChangeSet("Подмена ванильных портретов-моделей");
        changeSet.note("Всего имён: " + broken.size() + ", из них дописанных текстурой: " + fromTextures);
        if (broken.isEmpty()) {
            return changeSet;
        }

        StringBuilder text = new StringBuilder();
        text.append("# Подмена ванильных портретов, заданных 3D-моделью (entity).\n");
        text.append("# Сгенерировано Stellaris Portrait Studio.\n");
        text.append("# Дописать texturefile к такому портрету недостаточно — модель побеждает,\n");
        text.append("# поэтому картинка объявляется под алиасом, а на ванильное имя вешается группа.\n");
        text.append("portraits = {\n");
        for (Map.Entry<String, String> entry : broken.entrySet()) {
            text.append("\t").append(entry.getKey()).append(ALIAS_SUFFIX)
                    .append(" = { texturefile = \"").append(entry.getValue()).append("\"   }\n");
        }
        text.append("}\n");
        text.append("portrait_groups = {\n");
        for (String name : broken.keySet()) {
            String alias = name + ALIAS_SUFFIX;
            text.append("\t").append(name).append(" = {\n");
            text.append("\t\tdefault = ").append(alias).append("\n");
            for (String context : new String[]{"game_setup", "species", "pop", "leader", "ruler"}) {
                text.append("\t\t").append(context)
                        .append(" = { set = { portraits = { ").append(alias).append(" } } }\n");
            }
            text.append("\t}\n");
        }
        text.append("}\n");

        Path target = modDir.resolve(PortraitScanner.PORTRAITS_DIR).resolve(fileName);
        return changeSet.add(Change.text(target, text.toString()));
    }
}
