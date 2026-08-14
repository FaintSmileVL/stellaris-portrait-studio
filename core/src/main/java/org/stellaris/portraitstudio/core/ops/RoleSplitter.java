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
 * Раздаёт портреты слота по ролям: кого видит правитель, лидеры, население и экран создания
 * империи. Каждой роли можно отдать несколько лиц — игра выберет из них.
 * <p>
 * Границы возможного выяснены опытом в игре (4.4.6):
 * <ul>
 *   <li>контексты независимы — лидер берёт из {@code leader}, поп из {@code pop}, и порядок
 *       разделов в файле ни на что не влияет;</li>
 *   <li>{@code set} очищает список, вытесняя ваниль и чужие объявления, а {@code add} дописывает;</li>
 *   <li>условие работает только при {@code add}: {@code add = { trigger = { leader_class = … } }}
 *       отбирает по должности, тогда как несколько {@code set} с условиями подряд отдают всем
 *       первый список — условие там будто не проверяется;</li>
 *   <li>пустой {@code set = { portraits = { } }} чистит список начисто, и должности достаются
 *       ровно её лица, без общей примеси;</li>
 *   <li>список из нескольких имён даёт разные лица — так и получается разнообразие.</li>
 * </ul>
 */
public class RoleSplitter {
    /** Классы лидеров из common/leader_classes: по ним игра и различает должности. */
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

    /** Роли: контексты игры плюс должности лидеров, которые отбираются условием внутри leader. */
    public static List<String> roles() {
        List<String> roles = new ArrayList<>();
        roles.add("game_setup");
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

    /**
     * Раскладка по умолчанию: в конструкторе весь выбор, правителю и лидерам — по несколько лиц,
     * населению — всё остальное. Одно лицо на роль сделало бы всех правителей галактики близнецами.
     */
    public Map<String, List<String>> suggest(List<String> portraits) {
        Map<String, List<String>> byRole = new LinkedHashMap<>();
        if (portraits.isEmpty()) {
            return byRole;
        }
        byRole.put("game_setup", portraits);
        // делим на правителя, четыре должности и население; население получает остаток
        int parts = LEADER_ROLES.size() + 2;
        int share = Math.max(1, portraits.size() / parts);
        int at = 0;
        byRole.put("ruler", slice(portraits, at, at += share));
        for (String role : LEADER_ROLES) {
            byRole.put(role, slice(portraits, at, at += share));
        }
        byRole.put("pop", at < portraits.size()
                ? new ArrayList<>(portraits.subList(at, portraits.size())) : portraits);
        return byRole;
    }

    private static List<String> slice(List<String> portraits, int from, int to) {
        int start = Math.min(from, portraits.size() - 1);
        int end = Math.min(Math.max(to, start + 1), portraits.size());
        return new ArrayList<>(portraits.subList(start, end));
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
        text.append("# Сгенерировано Stellaris Portrait Studio. Роли — это контексты игры:\n");
        text.append("# должности лидеров группа не различает, проверено в 4.4.6.\n");
        text.append("portrait_groups = {\n");
        text.append("\t").append(slot).append(" = {\n");
        text.append("\t\tdefault = ").append(portraits.get(0)).append("\n");

        // выбор игрока: и на экране создания империи, и для вида целиком — весь список
        for (String context : List.of("game_setup", "species")) {
            text.append("\t\t").append(context).append(" = {\n");
            for (String line : GroupWriter.lines(byRole.get("game_setup"), vanillaCount)) {
                text.append("\t\t\t").append(line).append("\n");
            }
            text.append("\t\t}\n");
        }

        for (String context : List.of("ruler", "pop")) {
            text.append("\t\t").append(context).append(" = {\n");
            for (String line : GroupWriter.lines(byRole.get(context), vanillaCount)) {
                text.append("\t\t\t").append(line).append("\n");
            }
            text.append("\t\t}\n");
        }

        // должности отбираются условием, а условие срабатывает только при add. Пустой set в начале
        // вычищает ваниль и чужие объявления начисто, поэтому должность получает ровно свои лица
        text.append("\t\tleader = {\n");
        text.append("\t\t\tset = { portraits = { } }\n");
        for (String role : LEADER_ROLES) {
            text.append("\t\t\tadd = { trigger = { leader_class = ").append(role)
                    .append(" } portraits = { ").append(String.join(" ", byRole.get(role))).append(" } }\n");
        }
        text.append("\t\t}\n");
        text.append("\t}\n}\n");

        byRole.forEach((role, names) -> changeSet.note(role + ": " + String.join(" ", names)));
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
        return probeClasses(slot, "set");
    }

    /**
     * @param keyword {@code set} или {@code add}. В ванильных группах set не встречается ни разу —
     *                все условия написаны через add, — поэтому стоит проверить и его: если условия
     *                при add отбирают лицо по должности, дело было в операторе, а не в триггере.
     */
    public ChangeSet probeClasses(String slot, String keyword) throws IOException {
        ChangeSet changeSet = new ChangeSet("Проверка классов лидеров через " + keyword
                + " на слоте " + slot);
        List<String> portraits = portraitsOf(slot);
        if (portraits.size() < LEADER_ROLES.size()) {
            changeSet.note("Нужно хотя бы " + LEADER_ROLES.size() + " портрета в слоте");
            return changeSet;
        }

        StringBuilder text = new StringBuilder();
        text.append("# Проверка: различает ли группа классы лидеров, оператор ").append(keyword).append(".\n");
        text.append("# Сгенерировано Stellaris Portrait Studio.\n");
        text.append("portrait_groups = {\n\t").append(slot).append(" = {\n");
        text.append("\t\tdefault = ").append(portraits.get(0)).append("\n");
        text.append("\t\tleader = {\n");
        for (int at = 0; at < LEADER_ROLES.size(); at++) {
            String role = LEADER_ROLES.get(at);
            String face = portraits.get(at);
            text.append("\t\t\t").append(keyword).append(" = { trigger = { leader_class = ").append(role)
                    .append(" } portraits = { ").append(face).append(" } }\n");
            changeSet.note(role + ": " + face);
        }
        text.append("\t\t}\n\t}\n}\n");
        changeSet.note("Смотрите в игре: лицо строго по должности, вразнобой из четырёх, или одно на всех");
        return changeSet.add(Change.text(fileOf(slot), text.toString()));
    }

    /**
     * Третья проверка, самая чистая: работает ли условие вообще.
     * <p>
     * set очищает список — это уже подтверждено, — и оставляет одно лицо. Следом одно-единственное
     * add с условием на учёного добавляет второе. Тогда у учёных лицо будет одним из двух, а у всех
     * остальных — только первое. Второе лицо у командующего означает, что условие не вычисляется.
     */
    public ChangeSet probeTrigger(String slot) throws IOException {
        ChangeSet changeSet = new ChangeSet("Проверка условия leader_class на слоте " + slot);
        List<String> portraits = portraitsOf(slot);
        if (portraits.size() < 2) {
            changeSet.note("Нужно хотя бы два портрета в слоте");
            return changeSet;
        }
        String common = portraits.get(0);
        String forScientist = portraits.get(1);

        StringBuilder text = new StringBuilder();
        text.append("# Проверка: вычисляется ли leader_class внутри группы.\n");
        text.append("# Сгенерировано Stellaris Portrait Studio.\n");
        text.append("portrait_groups = {\n\t").append(slot).append(" = {\n");
        text.append("\t\tdefault = ").append(common).append("\n");
        text.append("\t\tleader = {\n");
        text.append("\t\t\tset = { portraits = { ").append(common).append(" } }\n");
        text.append("\t\t\tadd = { trigger = { leader_class = scientist } portraits = { ")
                .append(forScientist).append(" } }\n");
        text.append("\t\t}\n\t}\n}\n");

        changeSet.note("всем лидерам: " + common);
        changeSet.note("учёным вдобавок: " + forScientist);
        changeSet.note("Если второе лицо встретится у командующего или чиновника — условие не работает");
        return changeSet.add(Change.text(fileOf(slot), text.toString()));
    }

    /**
     * Четвёртая проверка: очищает ли список пустой {@code set = { portraits = { } }}.
     * <p>
     * Если да, общее лицо после очистки не нужно, и каждая должность получит строго свои портреты.
     * Если пустой список игру не устраивает, в слоте покажется ваниль или дефолт — это тоже ответ.
     */
    public ChangeSet probeEmpty(String slot) throws IOException {
        ChangeSet changeSet = new ChangeSet("Проверка пустого set на слоте " + slot);
        List<String> portraits = portraitsOf(slot);
        if (portraits.size() < LEADER_ROLES.size()) {
            changeSet.note("Нужно хотя бы " + LEADER_ROLES.size() + " портрета в слоте");
            return changeSet;
        }

        StringBuilder text = new StringBuilder();
        text.append("# Проверка: очищает ли список пустой set, без общего лица.\n");
        text.append("# Сгенерировано Stellaris Portrait Studio.\n");
        text.append("portrait_groups = {\n\t").append(slot).append(" = {\n");
        text.append("\t\tdefault = ").append(portraits.get(0)).append("\n");
        text.append("\t\tleader = {\n");
        text.append("\t\t\tset = { portraits = { } }\n");
        for (int at = 0; at < LEADER_ROLES.size(); at++) {
            String role = LEADER_ROLES.get(at);
            String face = portraits.get(at);
            text.append("\t\t\tadd = { trigger = { leader_class = ").append(role)
                    .append(" } portraits = { ").append(face).append(" } }\n");
            changeSet.note(role + ": " + face);
        }
        text.append("\t\t}\n\t}\n}\n");
        changeSet.note("Лицо строго по должности — пустой set очищает; ваниль или общее лицо — нет");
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
            // должности стоят условием внутри leader, остальные роли — это контексты целиком
            Matcher matcher = LEADER_ROLES.contains(role)
                    ? Pattern.compile("leader_class\\s*=\\s*" + role
                            + "\\s*\\}\\s*portraits\\s*=\\s*\\{([^}]*)\\}").matcher(text)
                    : Pattern.compile("(?m)^\\s*" + role + "\\s*=\\s*\\{(.*?)^\\s*\\}", Pattern.DOTALL)
                            .matcher(text);
            if (!matcher.find()) {
                continue;
            }
            List<String> names = new ArrayList<>();
            Matcher lists = Pattern.compile("portraits\\s*=\\s*\\{([^}]*)\\}").matcher(matcher.group(1));
            String body = lists.find() ? null : matcher.group(1);
            lists.reset();
            while (body == null && lists.find()) {
                addNames(names, lists.group(1));
            }
            if (body != null) {
                addNames(names, body);
            }
            if (!names.isEmpty()) {
                byRole.put(role, names);
            }
        }
        return byRole;
    }

    private static void addNames(List<String> names, String list) {
        for (String name : list.trim().split("\\s+")) {
            if (!name.isEmpty() && !names.contains(name)) {
                names.add(name);
            }
        }
    }
}
