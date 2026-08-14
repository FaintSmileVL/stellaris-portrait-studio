package org.stellaris.portraitstudio.core.ops;

import org.stellaris.portraitstudio.core.PortraitData;
import org.stellaris.portraitstudio.core.PortraitScanner;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Раздаёт портреты слота по ролям: правитель, учёный, адмирал, генерал, губернатор, население.
 * <p>
 * Ваниль решает это одеждой — одна модель в костюме по должности. У плоских картинок одежды нет,
 * зато группа умеет то же самое напрямую: внутри контекстов {@code ruler}, {@code leader} и
 * {@code pop} стоят условия, и каждой роли можно отдать свои портреты.
 * <p>
 * В ванильных группах в триггерах встречается только пол, поэтому проверять раскладку следует
 * в игре, на одном слоте, прежде чем раздавать её всему моду.
 */
public class RoleSplitter {
    /** Должности лидеров, которые различает игра. */
    public static final List<String> LEADER_ROLES = List.of("scientist", "admiral", "general", "governor");

    private final Path gameDir;
    private final Path modDir;
    private final String filePrefix;

    public RoleSplitter(Path gameDir, Path modDir, String filePrefix) {
        this.gameDir = gameDir;
        this.modDir = modDir;
        this.filePrefix = filePrefix;
    }

    public ChangeSet plan(String slot) throws IOException {
        ChangeSet changeSet = new ChangeSet("Портреты по ролям для слота " + slot);
        PortraitData mod = PortraitScanner.readPortraits(modDir);
        int vanillaCount = gameDir == null ? 1
                : SlotDistributor.vanillaCount(PortraitScanner.readPortraits(gameDir), slot);
        List<String> portraits = new ArrayList<>(mod.portraitsOf(slot));
        portraits.removeIf(name -> !mod.textures.containsKey(name));
        if (portraits.isEmpty()) {
            changeSet.note("В слоте " + slot + " нет портретов мода — раскладывать нечего");
            return changeSet;
        }

        // одно лицо на роль: так в игре сразу видно, сработало или нет
        Map<String, List<String>> byRole = new LinkedHashMap<>();
        int at = 0;
        byRole.put("ruler", List.of(portraits.get(at++ % portraits.size())));
        for (String role : LEADER_ROLES) {
            byRole.put(role, List.of(portraits.get(at++ % portraits.size())));
        }
        List<String> rest = portraits.size() > at
                ? new ArrayList<>(portraits.subList(at, portraits.size())) : portraits;
        byRole.put("pop", rest);

        StringBuilder text = new StringBuilder();
        text.append("# Портреты по ролям для слота ").append(slot).append(".\n");
        text.append("# Сгенерировано Stellaris Portrait Studio. Ваниль различает роли одеждой,\n");
        text.append("# здесь то же самое сделано разными картинками.\n");
        text.append("portrait_groups = {\n");
        text.append("\t").append(slot).append(" = {\n");
        text.append("\t\tdefault = ").append(portraits.get(0)).append("\n");

        // в конструкторе империи и для вида в целом выбор остаётся полным: ванильные имена
        // вытесняются через set, а всё, что сверх их числа, дописывается add
        for (String context : List.of("game_setup", "species")) {
            text.append("\t\t").append(context).append(" = {\n");
            for (String line : GroupWriter.lines(portraits, vanillaCount)) {
                text.append("\t\t\t").append(line).append("\n");
            }
            text.append("\t\t}\n");
        }

        text.append("\t\truler = { set = { portraits = { ")
                .append(String.join(" ", byRole.get("ruler"))).append(" } } }\n");

        text.append("\t\tleader = {\n");
        for (String line : GroupWriter.lines(portraits, vanillaCount)) {
            text.append("\t\t\t").append(line).append("\n");
        }
        for (String role : LEADER_ROLES) {
            text.append("\t\t\tset = { trigger = { leader_class = ").append(role)
                    .append(" } portraits = { ").append(String.join(" ", byRole.get(role))).append(" } }\n");
        }
        text.append("\t\t}\n");

        text.append("\t\tpop = { set = { portraits = { ")
                .append(String.join(" ", byRole.get("pop"))).append(" } } }\n");
        text.append("\t}\n}\n");

        byRole.forEach((role, names) -> changeSet.note(role + ": " + String.join(" ", names)));
        changeSet.note("Проверьте в игре: назначьте лидера каждой должности и посмотрите на лицо");
        return changeSet.add(Change.text(modDir.resolve(PortraitScanner.PORTRAITS_DIR)
                .resolve(filePrefix + "roles_" + slot + ".txt"), text.toString()));
    }
}
