package org.stellaris.portraitstudio.app;

import org.stellaris.portraitstudio.core.GameLocator;
import org.stellaris.portraitstudio.core.ModEntry;
import org.stellaris.portraitstudio.core.PortraitScanner;
import org.stellaris.portraitstudio.core.audit.AuditReport;
import org.stellaris.portraitstudio.core.audit.Auditor;
import org.stellaris.portraitstudio.core.audit.Issue;
import org.stellaris.portraitstudio.core.audit.SetCoverage;
import org.stellaris.portraitstudio.core.ops.Applier;
import org.stellaris.portraitstudio.core.ops.Change;
import org.stellaris.portraitstudio.core.ops.ChangeSet;
import org.stellaris.portraitstudio.core.ops.DuplicateCleaner;
import org.stellaris.portraitstudio.core.ops.FolderClashFixer;
import org.stellaris.portraitstudio.core.ops.OverrideGenerator;
import org.stellaris.portraitstudio.core.ops.PortraitSetCleaner;
import org.stellaris.portraitstudio.core.ops.PortraitSetImporter;
import org.stellaris.portraitstudio.core.img.Cutout;
import org.stellaris.portraitstudio.core.img.Models;
import org.stellaris.portraitstudio.core.ops.Reorganizer;
import org.stellaris.portraitstudio.core.ops.RoleSplitter;
import org.stellaris.portraitstudio.core.ops.SheetCutter;
import org.stellaris.portraitstudio.core.ops.SlotDistributor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Консольный режим: те же операции, что и в интерфейсе. Изменения по умолчанию только показываются,
 * запись — по явному --apply.
 */
public class Cli {
    private static final String USAGE = String.join("\n",
            "Stellaris Portrait Studio",
            "",
            "  serve [--port N] [--no-browser]      интерфейс в браузере (режим по умолчанию)",
            "  audit --mod DIR [--also DIR]         покрытие слотов и найденные проблемы",
            "  duplicates --mod DIR                 картинки-дубликаты по содержимому",
            "  dedupe --mod DIR [--apply]           убрать копии: уходит та, что нашлась позже",
            "  reorganize --mod DIR [--apply]       разложить картинки по классам, наборам и слотам",
            "  folders --mod DIR [--apply]          переименовать папки, спорящие с ванильными",
            "  fill --mod DIR --set NAME [--slots a,b] [--apply]",
            "  fix --mod DIR [--apply]              подмена ванильных портретов-моделей",
            "  roles --mod DIR --slot NAME [--apply]  свои портреты правителю, учёному, адмиралу",
            "  import --mod DIR --from DIR --name NAME --slot SLOT [--apply]",
            "  clean --mod DIR --target SLOT[,SET] [--only NAME,NAME] [--apply]",
            "                                       снять сделанное: слот снова ванильный",
            "  restore --mod DIR [--stamp NAME] [--apply]   вернуть мод к состоянию до правки",
            "  cutout --from DIR --to DIR [--neural] [--keep-holes] [--apply]",
            "                                       вырезать фигуры из листов с артом",
            "  model [--download]                   нейросеть для вырезания: где лежит и скачать",
            "",
            "  --game DIR   папка игры (по умолчанию находится сама)",
            "  --apply      записать изменения, сделав бэкап в .sps-backup",
            "  --version    версия сборки");

    /** Состояние нейросети и её загрузка: качать почти три сотни мегабайт молча нельзя. */
    private int model(boolean download) throws IOException {
        if (!download) {
            System.out.println("Папка: " + Models.home());
            System.out.println(Models.ready()
                    ? "Нейросеть готова к работе"
                    : "Не хватает " + (Models.weight() >> 20) + " МБ. Запустите: model --download");
            return 0;
        }
        System.out.println("Качаю " + (Models.weight() >> 20) + " МБ в " + Models.home());
        long[] shown = {-1};
        Models.download(new org.stellaris.portraitstudio.core.Progress() {
            @Override
            public void step(int done, int total) {
                if (done != shown[0]) {                  // строка на мегабайт, а не на каждый блок
                    shown[0] = done;
                    System.out.print("\r  " + done + " / " + total + " МБ");
                }
            }

            @Override
            public boolean cancelled() {
                return false;
            }
        });
        System.out.println();
        System.out.println(Models.ready() ? "Готово" : "Загрузка не завершилась");
        return Models.ready() ? 0 : 1;
    }

    public int run(String[] args) throws IOException {
        Map<String, String> options = parse(args);
        String command = args[0];
        if (command.equals("--help") || command.equals("-h") || command.equals("help")) {
            System.out.println(USAGE);
            return 0;
        }
        if (command.equals("--version") || command.equals("version")) {
            System.out.println("Stellaris Portrait Studio " + Version.current());
            return 0;
        }

        boolean writing = options.containsKey("apply");
        // нейросеть живёт в папке данных пользователя и ни к моду, ни к игре отношения не имеет
        if (command.equals("model")) {
            return model(options.containsKey("download"));
        }

        // вырезание работает с обычными папками картинок, мод ему не нужен
        if (command.equals("cutout")) {
            if (!options.containsKey("from") || !options.containsKey("to")) {
                System.err.println("Укажите --from ПАПКА и --to ПАПКА");
                return 2;
            }
            double minPart = options.containsKey("min-part")
                    ? Double.parseDouble(options.get("min-part")) : Cutout.MIN_PART;
            Path to = Paths.get(options.get("to"));
            // фигура, написанная цветом листа, сама выглядит просветом: для таких листов есть флаг
            boolean holes = !options.containsKey("keep-holes");
            SheetCutter cutter = new SheetCutter(Paths.get(options.get("from")), to);
            if (options.containsKey("neural") && !Models.ready()) {
                System.err.println("Нейросеть ещё не скачана. Запустите: model --download");
                return 2;
            }
            return execute(cutter.plan(minPart, holes, options.containsKey("neural")), to, writing);
        }

        Path modDir = options.containsKey("mod") ? Paths.get(options.get("mod")) : null;
        if (modDir == null) {
            System.err.println("Укажите мод через --mod");
            return 2;
        }
        if (!Files.isDirectory(modDir)) {
            System.err.println("Папки мода нет: " + modDir);
            return 2;
        }
        boolean apply = options.containsKey("apply");

        // откат живёт внутри мода и об игре ничего не знает — искать её здесь незачем
        if (command.equals("restore")) {
            return restore(modDir, options.get("stamp"), apply);
        }

        if (!ModEntry.isMod(modDir)) {
            System.err.println("В папке нет " + ModEntry.DESCRIPTOR + ", игра такой мод не увидит: " + modDir);
            return 2;
        }

        Path gameDir = resolveGame(options.get("game"));
        if (gameDir == null) {
            System.err.println("Не найдена папка игры. Укажите её через --game");
            return 2;
        }

        switch (command) {
            case "audit":
                return audit(gameDir, modDir, options.get("also"));
            case "duplicates":
                return duplicates(gameDir, modDir);
            case "dedupe":
                return dedupe(gameDir, modDir, apply);
            case "folders":
                return execute(new FolderClashFixer(gameDir, modDir).plan(), modDir, apply);
            case "reorganize":
                return execute(new Reorganizer(gameDir, modDir).plan(), modDir, apply);
            case "fill":
                return execute(new SlotDistributor(gameDir, modDir, Session.FILE_PREFIX)
                        .plan(options.get("set"), split(options.get("slots"))), modDir, apply);
            case "fix":
                return execute(new OverrideGenerator(gameDir, modDir, Session.FILE_PREFIX).plan(), modDir, apply);
            case "roles": {
                RoleSplitter splitter = new RoleSplitter(gameDir, modDir, Session.FILE_PREFIX);
                String slot = options.get("slot");
                String probe = options.get("probe");
                ChangeSet plan = probe == null ? splitter.plan(slot)
                        : "classes".equals(probe) ? splitter.probeClasses(slot)
                        : "classes-add".equals(probe) ? splitter.probeClasses(slot, "add")
                        : "trigger".equals(probe) ? splitter.probeTrigger(slot)
                        : "empty".equals(probe) ? splitter.probeEmpty(slot)
                        : splitter.probe(slot);
                return execute(plan, modDir, apply);
            }
            case "clean":
                return execute(new PortraitSetCleaner(modDir)
                        .plan(split(options.get("target")), split(options.get("only"))), modDir, apply);
            case "import":
                return execute(new PortraitSetImporter(gameDir, modDir, Session.FILE_PREFIX)
                        .plan(Paths.get(options.get("from")), options.get("name"), options.get("slot")),
                        modDir, apply);
            default:
                System.err.println("Неизвестная команда: " + command);
                System.err.println(USAGE);
                return 2;
        }
    }

    private int audit(Path gameDir, Path modDir, String companion) throws IOException {
        Auditor auditor = new Auditor(gameDir, modDir);
        if (companion != null) {
            for (String path : split(companion)) {
                auditor.withCompanion(Paths.get(path));
            }
        }
        AuditReport report = auditor.run();

        for (SetCoverage set : report.coverage()) {
            String mark = set.complete() ? "OK" : (set.covered() == 0 ? "--" : "~~");
            System.out.printf("%s %-28s %-18s %d/%d%n", mark, set.set(), set.speciesClass(),
                    set.covered(), set.total());
        }
        System.out.printf("%nИТОГО: %d/%d слотов закрыто модом%n", report.coveredSlots(), report.totalSlots());

        for (Issue.Type type : Issue.Type.values()) {
            List<Issue> issues = report.issuesOf(type);
            if (issues.isEmpty()) {
                continue;
            }
            System.out.println("\n" + label(type.severity()) + " " + describe(type) + " — " + issues.size());
            for (Issue issue : issues) {
                System.out.println("   " + issue.subject()
                        + (issue.detail() == null ? "" : " -> " + issue.detail()));
            }
        }
        return 0;
    }

    private int duplicates(Path gameDir, Path modDir) throws IOException {
        List<Issue> issues = new Auditor(gameDir, modDir).findDuplicateImages();
        System.out.println("Дубликатов картинок: " + issues.size());
        for (Issue issue : issues) {
            System.out.println("   " + issue.subject() + " == " + issue.detail());
        }
        return 0;
    }

    /**
     * Без --stamp показывает точки отката, с ним — что вернётся, и только с --apply возвращает.
     * Порядок тот же, что у остальных команд: сначала посмотреть, потом писать.
     */
    private int restore(Path modDir, String stamp, boolean apply) throws IOException {
        Applier applier = new Applier(modDir);
        List<Applier.Point> points = applier.backups();
        if (points.isEmpty()) {
            System.out.println("Точек отката нет: " + modDir.resolve(Applier.BACKUP_DIR));
            return 0;
        }
        if (stamp == null) {
            System.out.println("Точки отката, свежие сверху:");
            for (Applier.Point point : points) {
                System.out.printf("   %s  %-40s файлов: %d%n", point.stamp, point.title, point.files);
            }
            System.out.println("\nПовторите с --stamp ИМЯ, чтобы посмотреть её, и с --apply, чтобы вернуть.");
            return 0;
        }

        Applier.Point chosen = null;
        for (Applier.Point point : points) {
            if (point.stamp.equals(stamp)) {
                chosen = point;
                break;
            }
        }
        if (chosen == null) {
            System.err.println("Нет такой точки отката: " + stamp);
            return 2;
        }

        System.out.println(chosen.stamp + "  " + chosen.title);
        for (String entry : Applier.entries(chosen)) {
            System.out.println("   " + entry);
        }
        if (!apply) {
            System.out.println("\nЭто предпросмотр. Повторите с --apply, чтобы вернуть мод к этому состоянию.");
            return 0;
        }
        Applier.Result result = applier.restore(chosen.dir);
        System.out.println("\nВозвращено файлов: " + result.written
                + ", удалено созданных: " + result.deleted);
        return 0;
    }

    /** Убирает найденные копии: из пары уходит та, что встретилась позже. */
    private int dedupe(Path gameDir, Path modDir, boolean apply) throws IOException {
        List<Issue> duplicates = new Auditor(gameDir, modDir).findDuplicateImages();
        System.out.println("Копий найдено: " + duplicates.size());
        if (duplicates.isEmpty()) {
            return 0;
        }
        Set<String> scripted = new LinkedHashSet<>(PortraitScanner.readScriptedPortraits(gameDir).keySet());
        scripted.addAll(PortraitScanner.readScriptedPortraits(modDir).keySet());
        return execute(new DuplicateCleaner(modDir, scripted).plan(duplicates), modDir, apply);
    }

    private int execute(ChangeSet plan, Path modDir, boolean apply) throws IOException {
        System.out.println(plan.title());
        for (String note : plan.notes()) {
            System.out.println("   " + note);
        }
        if (plan.isEmpty()) {
            System.out.println("Изменений нет.");
            return 0;
        }
        for (Change change : plan.changes()) {
            System.out.println("   " + change.kind() + " " + modDir.relativize(change.target()));
        }
        if (!apply) {
            System.out.println("\nЭто предпросмотр. Повторите с --apply, чтобы записать.");
            return 0;
        }
        Applier.Result result = new Applier(modDir).apply(plan);
        System.out.println("\nЗаписано файлов: " + result.written
                + (result.backup == null ? "" : ", бэкап: " + result.backup));
        return 0;
    }

    /** Метка серьёзности: в консоли цвета нет, поэтому её приходится называть словом. */
    private static String label(Issue.Severity severity) {
        switch (severity) {
            case ERROR:
                return "[не работает]";
            case WARNING:
                return "[работает не так]";
            default:
                return "[так и задумано]";
        }
    }

    private static String describe(Issue.Type type) {
        switch (type) {
            case BROKEN_TEXTURE:
                return "Ссылки на несуществующие картинки";
            case TEXTURE_OVER_ENTITY:
                return "Ванильные портреты-модели, подменённые текстурой (не сработает)";
            case VANILLA_PREVIEW:
                return "Слоты, где превью останется ванильным";
            case ADD_INSTEAD_OF_SET:
                return "Группы с add вместо set (ваниль остаётся в выборе)";
            case DANGLING_REFERENCE:
                return "Ссылки на портреты, которых нет ни в моде, ни в игре";
            case GROUP_OVERRIDES_VANILLA:
                return "Группы, подменяющие ванильный портрет (так и надо)";
            case GROUP_CALLED_BY_SCRIPT:
                return "Группы вне слотов, которые зовут скрипты по имени";
            case ORPHAN_GROUP:
                return "Группы, которые никто не зовёт: ни слот, ни ваниль, ни скрипт";
            case DUPLICATE_IMAGE:
                return "Одинаковые картинки под разными именами";
            default:
                return type.name();
        }
    }

    private Path resolveGame(String explicit) {
        if (explicit != null) {
            return Paths.get(explicit);
        }
        List<Path> found = GameLocator.findGameDirs();
        return found.isEmpty() ? null : found.get(0);
    }

    private static List<String> split(String value) {
        return value == null || value.isEmpty() ? List.of() : Arrays.asList(value.split(","));
    }

    /** Разбор вида --key value и флагов --key; своими силами, чтобы не тянуть зависимость. */
    private static Map<String, String> parse(String[] args) {
        Map<String, String> options = new LinkedHashMap<>();
        List<String> rest = new ArrayList<>();
        for (int i = 1; i < args.length; i++) {
            if (!args[i].startsWith("--")) {
                rest.add(args[i]);
                continue;
            }
            String key = args[i].substring(2);
            if (i + 1 < args.length && !args[i + 1].startsWith("--")) {
                options.put(key, args[++i]);
            } else {
                options.put(key, "");
            }
        }
        return options;
    }
}
