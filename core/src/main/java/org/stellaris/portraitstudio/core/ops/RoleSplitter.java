package org.stellaris.portraitstudio.core.ops;

import org.stellaris.portraitstudio.core.PortraitData;
import org.stellaris.portraitstudio.core.PortraitScanner;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    /**
     * Классы лидеров из common/leader_classes. В 4.x их четыре: адмиралов и генералов свели в
     * commander, губернаторов — в official. Старые имена в триггерах просто не срабатывают.
     */
    public static final List<String> LEADER_ROLES = List.of("commander", "official", "scientist", "envoy");

    private final Path gameDir;
    private final Path modDir;
    private final String filePrefix;

    public RoleSplitter(Path gameDir, Path modDir, String filePrefix) {
        this.gameDir = gameDir;
        this.modDir = modDir;
        this.filePrefix = filePrefix;
    }

    public ChangeSet plan(String slot) throws IOException {
        return plan(slot, null);
    }

    /** Все роли, которые различает раскладка: правитель, классы лидеров и население. */
    public static List<String> roles() {
        List<String> roles = new ArrayList<>();
        roles.add("ruler");
        roles.addAll(LEADER_ROLES);
        roles.add("pop");
        return roles;
    }

    /** Портреты слота, которые можно раздать по ролям: у них есть картинка. */
    public List<String> portraitsOf(String slot) throws IOException {
        PortraitData mod = PortraitScanner.readPortraits(modDir);
        List<String> portraits = new ArrayList<>(mod.portraitsOf(slot));
        portraits.removeIf(name -> !mod.textures.containsKey(name));
        return portraits;
    }

    /** Раскладка по умолчанию: по одному лицу на роль, остальное населению. */
    public Map<String, List<String>> suggest(List<String> portraits) {
        Map<String, List<String>> byRole = new LinkedHashMap<>();
        if (portraits.isEmpty()) {
            return byRole;
        }
        int at = 0;
        byRole.put("ruler", List.of(portraits.get(at++ % portraits.size())));
        for (String role : LEADER_ROLES) {
            byRole.put(role, List.of(portraits.get(at++ % portraits.size())));
        }
        byRole.put("pop", portraits.size() > at
                ? new ArrayList<>(portraits.subList(at, portraits.size())) : portraits);
        return byRole;
    }

    /** @param assignment роль -> портреты; null — разложить самому */
    public ChangeSet plan(String slot, Map<String, List<String>> assignment) throws IOException {
        ChangeSet changeSet = new ChangeSet("Портреты по ролям для слота " + slot);
        int vanillaCount = gameDir == null ? 1
                : SlotDistributor.vanillaCount(PortraitScanner.readPortraits(gameDir), slot);
        List<String> portraits = portraitsOf(slot);
        if (portraits.isEmpty()) {
            changeSet.note("В слоте " + slot + " нет портретов мода — раскладывать нечего");
            return changeSet;
        }

        // одно лицо на роль: так в игре сразу видно, сработало или нет
        Map<String, List<String>> byRole = new LinkedHashMap<>(suggest(portraits));
        if (assignment != null) {
            assignment.forEach((role, names) -> {
                if (names != null && !names.isEmpty()) {
                    byRole.put(role, names);
                }
            });
            // население забирает всё, что не досталось ролям: иначе часть лиц вообще не появится
            if (!assignment.containsKey("pop")) {
                List<String> rest = new ArrayList<>(portraits);
                for (String role : roles()) {
                    if (!role.equals("pop")) {
                        rest.removeAll(byRole.getOrDefault(role, List.of()));
                    }
                }
                byRole.put("pop", rest.isEmpty() ? portraits : rest);
            }
        }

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
        return changeSet.add(Change.text(fileOf(slot), text.toString()));
    }

    /**
     * Пробный файл для одного вопроса: разделены ли контексты между собой.
     * <p>
     * Каждый контекст получает своё единственное лицо, без единого триггера. Если в игре правитель,
     * лидер, поп и конструктор покажут разные лица — контексты независимы, и роли надо разводить
     * по ним. Если у всех окажется лицо последнего контекста — списки общие, и тогда роли
     * различаются только условиями внутри одной секции.
     */
    public ChangeSet probe(String slot) throws IOException {
        ChangeSet changeSet = new ChangeSet("Проверка контекстов на слоте " + slot);
        List<String> portraits = portraitsOf(slot);
        if (portraits.size() < GroupWriter.CONTEXTS.size()) {
            changeSet.note("Нужно хотя бы " + GroupWriter.CONTEXTS.size() + " портрета в слоте");
            return changeSet;
        }

        StringBuilder text = new StringBuilder();
        text.append("# Проверка: у каждого контекста своё лицо, условий нет.\n");
        text.append("# Сгенерировано Stellaris Portrait Studio.\n");
        text.append("portrait_groups = {\n\t").append(slot).append(" = {\n");
        text.append("\t\tdefault = ").append(portraits.get(0)).append("\n");
        // порядок ванильный: game_setup, species, pop, leader, ruler
        List<String> order = List.of("game_setup", "species", "pop", "leader", "ruler");
        for (int at = 0; at < order.size(); at++) {
            String face = portraits.get(at);
            text.append("\t\t").append(order.get(at))
                    .append(" = { set = { portraits = { ").append(face).append(" } } }\n");
            changeSet.note(order.get(at) + ": " + face);
        }
        text.append("\t}\n}\n");
        changeSet.note("Смотрите в игре: у правителя, лидера, попа и в конструкторе — разные лица или одно");
        return changeSet.add(Change.text(fileOf(slot), text.toString()));
    }

    /**
     * Вторая проверка: различает ли игра классы лидеров внутри одного контекста.
     * <p>
     * В leader кладём только условные списки, по лицу на класс, и ничего общего. Разные лица у
     * командующего, чиновника, учёного и посланника означают, что leader_class в группе работает;
     * одинаковые — что различать роли этим способом нельзя.
     */
    public ChangeSet probeClasses(String slot) throws IOException {
        ChangeSet changeSet = new ChangeSet("Проверка классов лидеров на слоте " + slot);
        List<String> portraits = portraitsOf(slot);
        if (portraits.size() < LEADER_ROLES.size()) {
            changeSet.note("Нужно хотя бы " + LEADER_ROLES.size() + " портрета в слоте");
            return changeSet;
        }

        StringBuilder text = new StringBuilder();
        text.append("# Проверка: различает ли группа классы лидеров.\n");
        text.append("# Сгенерировано Stellaris Portrait Studio.\n");
        text.append("portrait_groups = {\n\t").append(slot).append(" = {\n");
        text.append("\t\tdefault = ").append(portraits.get(0)).append("\n");
        text.append("\t\tleader = {\n");
        for (int at = 0; at < LEADER_ROLES.size(); at++) {
            String role = LEADER_ROLES.get(at);
            String face = portraits.get(at);
            text.append("\t\t\tset = { trigger = { leader_class = ").append(role)
                    .append(" } portraits = { ").append(face).append(" } }\n");
            changeSet.note(role + ": " + face);
        }
        text.append("\t\t}\n\t}\n}\n");
        changeSet.note("Смотрите в игре: у командующего, чиновника, учёного и посланника — разные лица или одно");
        return changeSet.add(Change.text(fileOf(slot), text.toString()));
    }

    private Path fileOf(String slot) {
        return modDir.resolve(PortraitScanner.PORTRAITS_DIR).resolve(filePrefix + "roles_" + slot + ".txt");
    }

    /**
     * Чем роли заняты сейчас: читаем свой же файл, чтобы страница показывала не предложение,
     * а то, что лежит в моде. Пустая карта — раскладки ещё нет.
     */
    public Map<String, List<String>> readAssignment(String slot) throws IOException {
        Map<String, List<String>> byRole = new LinkedHashMap<>();
        Path file = fileOf(slot);
        if (!Files.isRegularFile(file)) {
            return byRole;
        }
        String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        for (String role : roles()) {
            Pattern pattern = role.equals("ruler") || role.equals("pop")
                    ? Pattern.compile(role + "\\s*=\\s*\\{\\s*set\\s*=\\s*\\{\\s*portraits\\s*=\\s*\\{([^}]*)\\}")
                    : Pattern.compile("leader_class\\s*=\\s*" + role
                            + "\\s*\\}\\s*portraits\\s*=\\s*\\{([^}]*)\\}");
            Matcher matcher = pattern.matcher(text);
            if (matcher.find()) {
                List<String> names = new ArrayList<>();
                for (String name : matcher.group(1).trim().split("\\s+")) {
                    if (!name.isEmpty()) {
                        names.add(name);
                    }
                }
                byRole.put(role, names);
            }
        }
        return byRole;
    }
}
