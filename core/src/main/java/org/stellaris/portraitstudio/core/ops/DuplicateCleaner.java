package org.stellaris.portraitstudio.core.ops;

import org.stellaris.portraitstudio.core.PortraitData;
import org.stellaris.portraitstudio.core.PortraitScanner;
import org.stellaris.portraitstudio.core.audit.Issue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Убирает копии картинок, найденные поиском дубликатов.
 * <p>
 * Из пары уходит та, что встретилась позже: первая остаётся на месте, поэтому ссылки на неё нигде
 * не меняются. Удалить мало — надо ещё вычистить объявление портрета и его имя из групп, иначе на
 * месте копии останется ссылка в никуда.
 * <p>
 * Дырки в нумерации после этого закрываются переименованием, но только там, где это безопасно:
 * имя, которое зовут прескриптованные империи или события, переименовывать нельзя.
 */
public class DuplicateCleaner {
    private static final Pattern NUMBERED = Pattern.compile("^(.*?)(\\d+)$");

    private final Path modDir;
    private final Set<String> scripted;

    /**
     * @param scripted имена, которые зовут скрипты: их не переименовываем, чего бы это ни стоило
     */
    public DuplicateCleaner(Path modDir, Set<String> scripted) {
        this.modDir = modDir;
        this.scripted = scripted;
    }

    public ChangeSet plan(List<Issue> duplicates) throws IOException {
        return plan(duplicates, true);
    }

    /**
     * @param renumber закрывать ли дырки в нумерации оставшихся портретов
     */
    public ChangeSet plan(List<Issue> duplicates, boolean renumber) throws IOException {
        ChangeSet changeSet = new ChangeSet("Удаление копий картинок");
        PortraitData mod = PortraitScanner.readPortraits(modDir);

        // путь картинки -> имена портретов, которые на неё ссылаются
        Map<String, List<String>> byTexture = new LinkedHashMap<>();
        for (Map.Entry<String, String> texture : mod.textures.entrySet()) {
            byTexture.computeIfAbsent(texture.getValue(), key -> new ArrayList<>()).add(texture.getKey());
        }

        Set<String> namesToDrop = new LinkedHashSet<>();
        Set<String> filesToDelete = new LinkedHashSet<>();
        Map<String, String> replacement = new LinkedHashMap<>();     // убираемое имя -> остающееся
        for (Issue duplicate : duplicates) {
            String copy = duplicate.subject();
            String kept = duplicate.detail();
            List<String> copyNames = byTexture.getOrDefault(copy, List.of());
            List<String> keptNames = byTexture.getOrDefault(kept, List.of());
            if (copyNames.isEmpty() || keptNames.isEmpty()) {
                continue;                                // мод изменился с момента поиска
            }
            filesToDelete.add(copy);
            for (String name : copyNames) {
                namesToDrop.add(name);
                replacement.put(name, keptNames.get(0));
            }
        }
        if (namesToDrop.isEmpty()) {
            changeSet.note("Копий, которые можно убрать, не нашлось");
            return changeSet;
        }

        Map<String, String> renames = renumber
                ? renames(mod, namesToDrop) : new LinkedHashMap<>();

        for (Path file : rulesFiles()) {
            String before = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            String after = before;
            for (String name : namesToDrop) {
                after = removeDeclaration(after, name);
                after = removeMentions(after, name, replacement.get(name));
            }
            after = refillSetLists(after, namesToDrop);
            for (Map.Entry<String, String> rename : renames.entrySet()) {
                after = after.replaceAll("\\b" + Pattern.quote(rename.getKey()) + "\\b",
                        Matcher.quoteReplacement(rename.getValue()));
            }
            if (!after.equals(before)) {
                changeSet.add(Change.text(file, after));
            }
        }

        for (String texture : filesToDelete) {
            changeSet.add(Change.delete(modDir.resolve(texture)));
        }
        // переименование картинки — это копия под новым именем и удаление старой
        for (Map.Entry<String, String> rename : renames.entrySet()) {
            String texture = mod.textures.get(rename.getKey());
            if (texture == null) {
                continue;
            }
            Path from = modDir.resolve(texture);
            Path to = from.resolveSibling(rename.getValue() + extensionOf(texture));
            changeSet.add(Change.image(to, from, 0));
            changeSet.add(Change.delete(from));
        }

        changeSet.note("Убрано копий: " + filesToDelete.size());
        changeSet.note("Портретов удалено из правил: " + namesToDrop.size());
        if (!renames.isEmpty()) {
            changeSet.note("Последних номеров переставлено на освободившиеся места: " + renames.size());
        }
        return changeSet;
    }

    /**
     * Новые имена для оставшихся портретов серии {@code имя_NN}: после удаления в нумерации остаются
     * дырки. Закрываем их последними номерами серии — переименований выходит столько же, сколько
     * дырок, тогда как сдвиг всего хвоста задел бы каждого, кто идёт следом.
     * <p>
     * Серию трогаем целиком или не трогаем вовсе: имя, которое зовёт скрипт, переименовывать нельзя.
     */
    private Map<String, String> renames(PortraitData mod, Set<String> dropped) {
        Map<String, List<String>> series = new LinkedHashMap<>();
        for (String name : mod.textures.keySet()) {
            Matcher matcher = NUMBERED.matcher(name);
            if (matcher.matches()) {
                series.computeIfAbsent(matcher.group(1), key -> new ArrayList<>()).add(name);
            }
        }

        Map<String, String> renames = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> entry : series.entrySet()) {
            List<String> names = entry.getValue();
            boolean touched = names.stream().anyMatch(dropped::contains);
            boolean safe = names.stream().noneMatch(scripted::contains)
                    && names.stream().noneMatch(mod.groups::contains);
            if (!touched || !safe) {
                continue;
            }

            List<String> survivors = new ArrayList<>();
            int first = Integer.MAX_VALUE;
            for (String name : names) {
                first = Math.min(first, numberOf(name));
                if (!dropped.contains(name)) {
                    survivors.add(name);
                }
            }
            survivors.sort((left, right) -> Integer.compare(numberOf(left), numberOf(right)));

            // после чистки серия должна занять номера подряд, начиная с прежнего первого
            int last = first + survivors.size() - 1;
            List<Integer> holes = new ArrayList<>();
            Set<Integer> taken = new LinkedHashSet<>();
            survivors.forEach(name -> taken.add(numberOf(name)));
            for (int number = first; number <= last; number++) {
                if (!taken.contains(number)) {
                    holes.add(number);
                }
            }

            int digits = digitsOf(names.get(0));
            int hole = 0;
            // с конца: именно последние номера и переезжают в освободившиеся места
            for (int at = survivors.size() - 1; at >= 0 && hole < holes.size(); at--) {
                String name = survivors.get(at);
                if (numberOf(name) <= last) {
                    break;                               // остальные уже стоят на своих местах
                }
                renames.put(name, entry.getKey() + String.format("%0" + digits + "d", holes.get(hole++)));
            }
        }
        return renames;
    }

    private static int numberOf(String name) {
        Matcher matcher = NUMBERED.matcher(name);
        return matcher.matches() ? Integer.parseInt(matcher.group(2)) : 0;
    }

    private static int digitsOf(String name) {
        Matcher matcher = NUMBERED.matcher(name);
        return matcher.matches() ? matcher.group(2).length() : 2;
    }

    private static String extensionOf(String texture) {
        int dot = texture.lastIndexOf('.');
        return dot < 0 ? ".png" : texture.substring(dot);
    }

    /**
     * Возвращает спискам set прежнюю длину, доливая имена из соседнего add.
     * <p>
     * set вытесняет ванильные портреты — по одному имени на каждый. Если удаление копии укоротило
     * этот список, вытеснять станет нечем и в слоте снова покажется ванильное лицо, хотя мод
     * ничего такого не просил. Имена для долива берём из add того же блока: там они уже свои.
     */
    public static String refillSetLists(String text, Set<String> removed) {
        List<String> lines = new ArrayList<>(List.of(text.split("\n", -1)));
        Set<Integer> emptied = new LinkedHashSet<>();     // строки add, из которых всё разобрали
        for (int at = 0; at < lines.size(); at++) {
            List<String> names = listIn(lines.get(at), "set");
            if (names == null) {
                continue;
            }
            int lost = 0;
            for (String name : names) {
                lost += removed.contains(name) ? 1 : 0;
            }
            if (lost == 0) {
                continue;
            }
            List<String> kept = new ArrayList<>(names);
            kept.removeAll(removed);
            for (int next = at + 1; next < lines.size() && lost > 0; next++) {
                if (lines.get(next).contains("}") && !lines.get(next).contains("add")) {
                    break;                               // блок кончился, доливать больше неоткуда
                }
                List<String> donors = listIn(lines.get(next), "add");
                if (donors == null) {
                    continue;
                }
                List<String> rest = new ArrayList<>(donors);
                rest.removeAll(removed);
                while (lost > 0 && !rest.isEmpty()) {
                    kept.add(rest.remove(0));
                    lost--;
                }
                if (rest.isEmpty()) {
                    emptied.add(next);
                } else {
                    lines.set(next, replaceList(lines.get(next), "add", rest));
                }
            }
            lines.set(at, replaceList(lines.get(at), "set", kept));
        }
        List<String> left = new ArrayList<>();
        for (int at = 0; at < lines.size(); at++) {
            if (!emptied.contains(at)) {
                left.add(lines.get(at));
            }
        }
        return String.join("\n", left);
    }

    /** Имена из строки вида {@code set = { portraits = { a b c } }}, или null, если это не она. */
    private static List<String> listIn(String line, String keyword) {
        Matcher matcher = listPattern(keyword).matcher(line);
        if (!matcher.find()) {
            return null;
        }
        List<String> names = new ArrayList<>();
        for (String name : matcher.group(1).trim().split("\\s+")) {
            if (!name.isEmpty()) {
                names.add(name);
            }
        }
        return names;
    }

    private static String replaceList(String line, String keyword, List<String> names) {
        return listPattern(keyword).matcher(line)
                .replaceFirst(Matcher.quoteReplacement(keyword + " = { portraits = { "
                        + String.join(" ", names) + " } }"));
    }

    private static Pattern listPattern(String keyword) {
        return Pattern.compile(keyword + "\\s*=\\s*\\{\\s*portraits\\s*=\\s*\\{([^}]*)\\}\\s*\\}");
    }

    /** Вырезает объявление портрета целиком; берём только блоки с картинкой, группы не трогаем. */
    static String removeDeclaration(String text, String name) {
        Matcher matcher = Pattern.compile("(?m)^[ \\t]*" + Pattern.quote(name) + "\\s*=\\s*\\{").matcher(text);
        while (matcher.find()) {
            int end = closingBrace(text, matcher.end() - 1);
            if (end < 0) {
                return text;
            }
            String block = text.substring(matcher.start(), end + 1);
            if (!block.contains("texturefile")) {
                continue;                                // это не объявление картинки, а что-то своё
            }
            int lineEnd = text.indexOf('\n', end);
            return text.substring(0, matcher.start()) + (lineEnd < 0 ? "" : text.substring(lineEnd + 1));
        }
        return text;
    }

    /**
     * Убирает имя из списков групп. В default его нельзя просто стереть — группа осталась бы без
     * портрета по умолчанию, поэтому туда встаёт оставшаяся из пары картинка.
     * <p>
     * Правятся только строки с этим именем: чужие файлы мы не переформатируем, иначе в правку
     * попал бы весь мод из-за одних лишь хвостовых пробелов.
     */
    static String removeMentions(String text, String name, String replacement) {
        Pattern mention = Pattern.compile("\\b" + Pattern.quote(name) + "\\b");
        if (!mention.matcher(text).find()) {
            return text;
        }
        List<String> lines = new ArrayList<>();
        for (String line : text.split("\n", -1)) {
            if (!mention.matcher(line).find()) {
                lines.add(line);
                continue;
            }
            String updated = line.replaceAll("(default\\s*=\\s*)" + Pattern.quote(name) + "\\b",
                    "$1" + Matcher.quoteReplacement(replacement));
            updated = updated.replaceAll("\\b" + Pattern.quote(name) + "\\b[ \\t]*", "");
            if (updated.trim().isEmpty() && !line.trim().isEmpty()) {
                continue;                                // в строке не осталось ничего, кроме отступа
            }
            lines.add(updated.replaceAll("[ \\t]+$", ""));
        }
        return String.join("\n", lines);
    }

    private static int closingBrace(String text, int openAt) {
        int depth = 0;
        for (int at = openAt; at < text.length(); at++) {
            char symbol = text.charAt(at);
            if (symbol == '{') {
                depth++;
            } else if (symbol == '}' && --depth == 0) {
                return at;
            }
        }
        return -1;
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
