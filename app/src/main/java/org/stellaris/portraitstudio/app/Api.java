package org.stellaris.portraitstudio.app;

import org.stellaris.portraitstudio.core.DlcIndex;
import org.stellaris.portraitstudio.core.GameLocator;
import org.stellaris.portraitstudio.core.ModEntry;
import org.stellaris.portraitstudio.core.PortraitData;
import org.stellaris.portraitstudio.core.PortraitScanner;
import org.stellaris.portraitstudio.core.PortraitSet;
import org.stellaris.portraitstudio.core.Progress;
import org.stellaris.portraitstudio.core.audit.AuditReport;
import org.stellaris.portraitstudio.core.audit.Auditor;
import org.stellaris.portraitstudio.core.audit.Issue;
import org.stellaris.portraitstudio.core.audit.SetCoverage;
import org.stellaris.portraitstudio.core.img.Cutout;
import org.stellaris.portraitstudio.core.img.Images;
import org.stellaris.portraitstudio.core.img.Models;
import org.stellaris.portraitstudio.core.img.Retouch;
import org.stellaris.portraitstudio.core.img.Segmenter;
import org.stellaris.portraitstudio.core.ops.Applier;
import org.stellaris.portraitstudio.core.ops.Change;
import org.stellaris.portraitstudio.core.ops.ChangeSet;
import org.stellaris.portraitstudio.core.ops.DuplicateCleaner;
import org.stellaris.portraitstudio.core.ops.FolderClashFixer;
import org.stellaris.portraitstudio.core.ops.OverrideGenerator;
import org.stellaris.portraitstudio.core.ops.PortraitSetAppender;
import org.stellaris.portraitstudio.core.ops.PortraitSetCleaner;
import org.stellaris.portraitstudio.core.ops.PortraitSetImporter;
import org.stellaris.portraitstudio.core.ops.RoleSplitter;
import org.stellaris.portraitstudio.core.ops.SheetCutter;
import org.stellaris.portraitstudio.core.ops.SlotDistributor;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/** Обработчики API. Вся логика живёт в ядре, здесь только перевод в JSON и обратно. */
public class Api {
    /** Сколько миниатюр показываем на папку: их читает диск, а решение принимается по первым. */
    private static final int PREVIEW_LIMIT = 60;
    /** Сколько вырезанных фигур держим в памяти до записи на диск. */
    private static final int CUT_LIMIT = 400;
    /** На сколько шагов назад можно отменить правку фигуры. */
    private static final int UNDO_DEPTH = 10;
    /** Насколько уверенной должна быть нейросеть, чтобы пиксель остался фигурой. */
    private static final int NEURAL_CUT = 40;

    /** Ответ сервера: статус, тип и тело. */
    public static class Response {
        final int status;
        final String contentType;
        final byte[] body;

        Response(int status, String contentType, byte[] body) {
            this.status = status;
            this.contentType = contentType;
            this.body = body;
        }

        static Response json(String json) {
            return new Response(200, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
        }

        static Response error(String message) {
            return new Response(400, "application/json; charset=utf-8",
                    Json.object().field("error", message).end().getBytes(StandardCharsets.UTF_8));
        }
    }

    /** Один идущий поиск копий на приложение: он загружает диск, второй такой же ни к чему. */
    static class Scan implements Progress {
        volatile int done;
        volatile int total;
        volatile boolean cancelled;
        volatile boolean finished;
        volatile String error;
        volatile List<Issue> issues = List.of();

        @Override
        public void step(int done, int total) {
            this.done = done;
            this.total = total;
        }

        @Override
        public boolean cancelled() {
            return cancelled;
        }
    }

    /** Идущая загрузка нейросети: она долгая, и страница спрашивает о ней отдельно. */
    static class Fetch implements Progress {
        volatile int done;
        volatile int total;
        volatile boolean finished;
        volatile String error;

        @Override
        public void step(int done, int total) {
            this.done = done;
            this.total = total;
        }

        @Override
        public boolean cancelled() {
            return false;
        }
    }

    private final Session session;
    private final AtomicReference<Scan> scan = new AtomicReference<>();
    private final AtomicReference<Fetch> download = new AtomicReference<>();
    private final AtomicReference<Segmenter> brain = new AtomicReference<>();
    /** Идёт ли прогрев: второй запрос, пришедший следом, не должен поднимать второй поток. */
    private final java.util.concurrent.atomic.AtomicBoolean warming =
            new java.util.concurrent.atomic.AtomicBoolean();
    /**
     * Вырезанные фигуры последнего разбора. Файлов у них ещё нет — пользователь смотрит и решает,
     * что оставить, поэтому они ждут здесь. Старшие вытесняются: держать в памяти целую папку
     * листов ни к чему, а вернуться к ним можно повторным разбором.
     */
    private final Map<String, SheetCutter.Piece> pieces = java.util.Collections.synchronizedMap(
            new LinkedHashMap<>(16, 0.75f, false) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, SheetCutter.Piece> eldest) {
                    return size() > CUT_LIMIT;
                }
            });
    /** Что было до правки — по фигуре на стопку: промахнуться щелчком по картинке легко. */
    private final Map<String, Deque<BufferedImage>> history = new java.util.concurrent.ConcurrentHashMap<>();
    /** И где фигура стояла в листе до правки: обрезка полей сдвигает её. */
    private final Map<String, Deque<int[]>> undoShift = new java.util.concurrent.ConcurrentHashMap<>();

    public Api(Session session) {
        this.session = session;
    }

    public Response handle(String path, Map<String, String> query) throws IOException {
        switch (path) {
            case "locate":
                return locate();
            case "settings":
                return settings();
            case "settings/save":
                return saveSetting(query.get("key"), query.get("value"));
            case "browse":
                return browse(query.get("path"));
            case "select":
                return select(query.get("game"), query.get("mod"), query.get("also"));
            case "audit":
                return audit();
            case "duplicates":
                return duplicates();
            case "duplicates/status":
                return duplicatesStatus();
            case "duplicates/cancel":
                return duplicatesCancel();
            case "sets":
                return sets();
            case "set":
                return setDetail(query.get("name"));
            case "slot":
                return slot(query.get("name"));
            case "plan/fill":
                return planFill(query.get("set"), query.get("slots"));
            case "plan/fix":
                return planFix();
            case "plan/folders":
                return planFolders();
            case "plan/duplicates":
                return planDuplicates(query.get("only"), query.get("renumber"));
            case "roles":
                return roles(query.get("slot"));
            case "plan/roles":
                return planRoles(query.get("slot"), query.get("map"));
            case "plan/import":
                return planImport(query.get("from"), query.get("name"), query.get("slot"),
                        query.get("files"), query.get("mode"), query.get("class"),
                        query.get("title"), query.get("target"), query.get("main"));
            case "plan/clean":
                return planClean(query.get("targets"), query.get("only"));
            case "apply":
                return apply(query.get("id"));
            case "backups":
                return backups();
            case "restore":
                return restore(query.get("stamp"));
            case "images":
                return images(query.get("path"), query.get("offset"), query.get("limit"));
            case "thumb":
                return thumb(query.get("path"), query.get("size"));
            case "cutout/sheets":
                return cutoutSheets(query.get("from"));
            case "cutout/sheet":
                return cutoutSheet(query.get("path"), query.get("tolerance"), query.get("min"),
                        query.get("holes"), query.get("engine"));
            case "cutout/piece":
                return cutoutPiece(query.get("name"), query.get("size"));
            case "cutout/edit":
                return cutoutEdit(query.get("name"), query.get("mode"), query.get("x"),
                        query.get("y"), query.get("w"), query.get("h"), query.get("tolerance"),
                        query.get("points"));
            case "cutout/split":
                return cutoutSplit(query.get("name"), query.get("points"), query.get("min"));
            case "cutout/undo":
                return cutoutUndo(query.get("name"));
            case "cutout/model":
                return modelState();
            case "cutout/model/download":
                return modelDownload();
            case "cutout/model/warm":
                return modelWarm();
            case "plan/cutout":
                return planCutout(query.get("to"), query.get("pieces"));
            default:
                // Страница читается с диска, а классы живут в памяти запущенного стенда: после
                // пересборки старый стенд отдаёт новый интерфейс и не знает его запросов. Со
                // стороны это выглядит поломкой кнопки, поэтому говорим, куда смотреть.
                return Response.error("неизвестный запрос: " + path
                        + " — похоже, интерфейс новее запущенной сборки. Перезапустите приложение");
        }
    }

    /**
     * Что было выбрано в прошлый раз. Хранит это приложение, а не браузер: стенд каждый раз
     * поднимается на новом порту, и память браузера, привязанная к адресу, обнулялась вместе с ним.
     */
    private Response settings() {
        Json json = Json.object();
        session.settings().all().forEach(json::field);
        return Response.json(json.end());
    }

    /** @param value пусто — настройку забываем: «ничего не выбрано» тоже состояние */
    private Response saveSetting(String key, String value) {
        if (key == null || key.isBlank()) {
            return Response.error("нужно имя настройки");
        }
        session.settings().put(key, value == null ? "" : value);
        return Response.json(Json.object().field("saved", key).end());
    }

    private Response locate() {
        List<String> games = new ArrayList<>();
        for (Path game : GameLocator.findGameDirs()) {
            games.add(Json.object()
                    .field("path", game.toString())
                    .field("version", GameLocator.readGameVersion(game))
                    .end());
        }
        return Response.json(Json.object()
                .raw("games", Json.array(games))
                .raw("mods", Json.array(describe(GameLocator.findLocalMods())))
                .raw("workshopMods", Json.array(describe(GameLocator.findWorkshopMods())))
                .field("localModsDir", GameLocator.localModsDir().toString())
                .field("appVersion", Version.current())
                // язык системы целиком, с регионом: zh-CN и pt-BR — это разные переводы
                .field("systemLang", java.util.Locale.getDefault().toLanguageTag())
                .end());
    }

    private static List<String> describe(List<ModEntry> mods) {
        List<String> described = new ArrayList<>();
        for (ModEntry mod : mods) {
            described.add(Json.object()
                    .field("path", mod.dir().toString())
                    .field("name", mod.name())
                    .field("version", mod.version())
                    .field("supported", mod.supportedVersion())
                    .field("workshop", mod.isWorkshop())
                    .end());
        }
        return described;
    }

    /** Файловый навигатор: браузер не отдаёт странице пути, поэтому по дискам ходим сами. */
    private Response browse(String rawPath) throws IOException {
        List<String> entries = new ArrayList<>();
        if (rawPath == null || rawPath.isEmpty()) {
            for (Path root : java.nio.file.FileSystems.getDefault().getRootDirectories()) {
                entries.add(Json.object()
                        .field("name", root.toString())
                        .field("path", root.toString())
                        .end());
            }
            return Response.json(Json.object()
                    .field("path", "")
                    .field("parent", null)
                    .field("images", 0)
                    .raw("dirs", Json.array(entries))
                    .end());
        }

        Path dir = Paths.get(rawPath).toAbsolutePath().normalize();
        if (!Files.isDirectory(dir)) {
            return Response.error("не папка: " + dir);
        }
        int images = 0;                                   // подсказка для выбора папки под импорт
        try (java.nio.file.DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            List<Path> dirs = new ArrayList<>();
            for (Path child : stream) {
                if (Files.isDirectory(child)) {
                    if (!child.getFileName().toString().startsWith(".")) {
                        dirs.add(child);
                    }
                } else if (Images.isImage(child)) {
                    images++;
                }
            }
            dirs.sort(Comparator.comparing(p -> p.getFileName().toString().toLowerCase()));
            for (Path child : dirs) {
                entries.add(Json.object()
                        .field("name", child.getFileName().toString())
                        .field("path", child.toString())
                        .field("isMod", Files.isRegularFile(child.resolve("descriptor.mod")))
                        .end());
            }
        } catch (IOException e) {
            return Response.error("нет доступа: " + dir);
        }
        Path parent = dir.getParent();
        return Response.json(Json.object()
                .field("path", dir.toString())
                .field("parent", parent == null ? "" : parent.toString())
                .field("images", images)
                .raw("dirs", Json.array(entries))
                .end());
    }

    /**
     * @param also соседние моды через '|': запятая встречается в именах папок, а вертикальная черта
     *             в путях Windows запрещена. Всё, что больше не является модом, молча выпадает —
     *             список приходит из сохранённого выбора и мог устареть, поэтому в ответе он
     *             уже очищенный.
     */
    private Response select(String game, String mod, String also) {
        if (game == null || mod == null) {
            return Response.error("нужны game и mod");
        }
        Path gameDir = Paths.get(game);
        Path modDir = Paths.get(mod);
        if (!Files.isDirectory(gameDir.resolve(PortraitScanner.PORTRAIT_SETS_DIR))) {
            return Response.error("в папке игры нет common/portrait_sets: " + gameDir);
        }
        if (!Files.isDirectory(modDir)) {
            return Response.error("папка мода не найдена: " + modDir);
        }
        // без дескриптора игра мод не увидит, а аудит показал бы пустое покрытие вместо ошибки
        if (!ModEntry.isMod(modDir)) {
            return Response.error("в папке нет " + ModEntry.DESCRIPTOR + ", это не мод: " + modDir);
        }

        List<Path> companions = new ArrayList<>();
        List<String> companionPaths = new ArrayList<>();
        if (also != null && !also.isEmpty()) {
            for (String path : also.split("\\|")) {
                Path companion = Paths.get(path);
                if (!path.isEmpty() && !companion.equals(modDir) && ModEntry.isMod(companion)) {
                    companions.add(companion);
                    companionPaths.add(companion.toString());
                }
            }
        }
        session.select(gameDir, modDir, companions);
        return Response.json(Json.object()
                .field("game", gameDir.toString())
                .field("mod", modDir.toString())
                .field("version", GameLocator.readGameVersion(gameDir))
                .strings("also", companionPaths)
                .end());
    }

    /**
     * Кто из портретов слота достаётся какой роли. Отдаём то, что уже лежит в моде, а если
     * раскладки ещё нет — предложение: по лицу на роль, остальное населению.
     */
    private Response roles(String slot) throws IOException {
        if (!session.ready()) {
            return Response.error("сначала выберите игру и мод");
        }
        if (slot == null) {
            return Response.error("нужно имя слота");
        }
        RoleSplitter splitter = new RoleSplitter(session.gameDir(), session.modDir(), Session.FILE_PREFIX);
        List<String> portraits = splitter.portraitsOf(slot);
        Map<String, List<String>> assignment = splitter.readAssignment(slot);
        boolean applied = !assignment.isEmpty();
        if (!applied) {
            assignment = splitter.suggest(portraits);
        }

        Map<Path, PortraitData> sources = readModAndCompanions();
        List<String> faces = new ArrayList<>();
        for (String portrait : portraits) {
            Path texture = texturePath(sources, portrait);
            faces.add(Json.object()
                    .field("name", portrait)
                    .field("path", texture == null ? null : texture.toString())
                    .end());
        }
        List<String> byRole = new ArrayList<>();
        for (String role : RoleSplitter.roles()) {
            byRole.add(Json.object()
                    .field("role", role)
                    .strings("portraits", assignment.getOrDefault(role, List.of()))
                    .end());
        }
        return Response.json(Json.object()
                .field("slot", slot)
                .field("applied", applied)
                .raw("portraits", Json.array(faces))
                .raw("roles", Json.array(byRole))
                .end());
    }

    /** @param map раскладка вида {@code роль:имя,имя|роль:имя}; пусто — разложить самому */
    private Response planRoles(String slot, String map) throws IOException {
        if (!session.ready()) {
            return Response.error("сначала выберите игру и мод");
        }
        if (slot == null) {
            return Response.error("нужно имя слота");
        }
        Map<String, List<String>> assignment = new LinkedHashMap<>();
        if (map != null && !map.isEmpty()) {
            for (String pair : map.split("\\|")) {
                int colon = pair.indexOf(':');
                if (colon > 0) {
                    assignment.put(pair.substring(0, colon),
                            Arrays.asList(pair.substring(colon + 1).split(",")));
                }
            }
        }
        return planResponse(new RoleSplitter(session.gameDir(), session.modDir(), Session.FILE_PREFIX)
                .plan(slot, assignment));
    }

    /** Разнообразие одного набора: лица, наряды и их произведение — вместе с именем набора. */
    private static String looks(AuditReport.SetLooks set) {
        return set == null ? "null" : Json.object()
                .field("set", set.set)
                .field("faces", set.faces)
                .field("outfits", set.outfits)
                .field("looks", set.looks())
                .end();
    }

    /** Выбранный мод и его соседи — в порядке, в котором их читает игра. */
    private List<Path> modAndCompanions() {
        List<Path> dirs = new ArrayList<>();
        dirs.add(session.modDir());
        dirs.addAll(session.companions());
        return dirs;
    }

    /** Данные каждого мода отдельно: texturefile указывает путь от своего корня, а не от общего. */
    private Map<Path, PortraitData> readModAndCompanions() throws IOException {
        Map<Path, PortraitData> sources = new LinkedHashMap<>();
        for (Path dir : modAndCompanions()) {
            sources.put(dir, PortraitScanner.readPortraits(dir));
        }
        return sources;
    }

    private static Path texturePath(Map<Path, PortraitData> sources, String portrait) {
        for (Map.Entry<Path, PortraitData> source : sources.entrySet()) {
            String texture = source.getValue().textures.get(portrait);
            if (texture != null) {
                return source.getKey().resolve(texture);
            }
        }
        return null;
    }

    private Response audit() throws IOException {
        if (!session.ready()) {
            return Response.error("сначала выберите игру и мод");
        }
        Auditor auditor = new Auditor(session.gameDir(), session.modDir());
        for (Path companion : session.companions()) {
            auditor.withCompanion(companion);
        }
        AuditReport report = auditor.run();

        // откуда набор: базовая игра или дополнение. Число слотов без этого читается неверно —
        // набор из дополнения виден не всем игрокам, и закрывать его не так спешно
        Map<String, String> dlc = DlcIndex.ofSets(session.gameDir());
        // свой набор мода снимается целиком и по имени, ванильный — только по своим слотам,
        // поэтому очистке нужно знать, чей набор перед ней
        Set<String> own = new java.util.LinkedHashSet<>();
        for (PortraitSet set : PortraitScanner.readPortraitSets(session.modDir())) {
            own.add(set.name());
        }
        List<String> coverage = new ArrayList<>();
        for (SetCoverage set : report.coverage()) {
            coverage.add(Json.object()
                    .field("set", set.set())
                    .field("class", set.speciesClass())
                    .field("covered", set.covered())
                    .field("total", set.total())
                    .field("own", own.contains(set.set()))
                    .field("dlc", dlc.get(set.set()))
                    .strings("missing", set.missing())
                    .end());
        }
        List<String> issues = new ArrayList<>();
        for (Issue issue : report.issues()) {
            issues.add(Json.object()
                    .field("type", issue.type().name())
                    .field("subject", issue.subject())
                    .field("detail", issue.detail())
                    .field("severity", issue.type().severity().name())
                    .field("fixable", issue.type().fixable())
                    .end());
        }
        return Response.json(Json.object()
                .field("covered", report.coveredSlots())
                .field("total", report.totalSlots())
                .field("modPerSlot", report.modPerSlot())
                .field("animatedSlots", report.animatedSlots())
                .field("vanillaModels", report.vanillaModels())
                .field("vanillaOutfits", report.vanillaOutfits())
                .field("playableSets", report.playableSets())
                .raw("typicalSet", looks(report.typicalSet()))
                .raw("richestSet", looks(report.richestSet()))
                .raw("coverage", Json.array(coverage))
                .raw("issues", Json.array(issues))
                .end());
    }

    /**
     * Поиск копий одной картинки под разными именами читает сотни мегабайт, поэтому идёт отдельным
     * потоком: запрос только запускает работу, а страница потом спрашивает, как она продвигается.
     */
    private Response duplicates() throws IOException {
        if (!session.ready()) {
            return Response.error("сначала выберите игру и мод");
        }
        Scan running = scan.get();
        if (running != null && !running.finished) {
            return duplicatesStatus();
        }
        Scan started = new Scan();
        scan.set(started);
        Path gameDir = session.gameDir();
        Path modDir = session.modDir();
        Thread worker = new Thread(() -> {
            try {
                started.issues = new Auditor(gameDir, modDir).findDuplicateImages(started);
            } catch (Exception e) {
                started.error = e.getMessage() == null ? e.toString() : e.getMessage();
            } finally {
                started.finished = true;
            }
        }, "duplicates");
        worker.setDaemon(true);                          // закрытое окно не должно держать приложение
        worker.start();
        return duplicatesStatus();
    }

    private Response duplicatesStatus() {
        Scan running = scan.get();
        if (running == null) {
            return Response.json(Json.object().field("running", false).field("finished", false).end());
        }
        if (running.error != null) {
            return Response.error(running.error);
        }
        List<String> issues = new ArrayList<>();
        for (Issue issue : running.finished ? running.issues : List.<Issue>of()) {
            // пути к самим картинкам: страница показывает пару рядом, иначе одинаковость на слово
            issues.add(Json.object()
                    .field("type", issue.type().name())
                    .field("subject", issue.subject())
                    .field("detail", issue.detail())
                    .field("severity", issue.type().severity().name())
                    .field("fixable", false)
                    .field("path", session.modDir().resolve(issue.subject()).toString())
                    .field("otherPath", session.modDir().resolve(issue.detail()).toString())
                    .end());
        }
        return Response.json(Json.object()
                .field("running", !running.finished)
                .field("finished", running.finished)
                .field("cancelled", running.cancelled)
                .field("done", running.done)
                .field("total", running.total)
                .raw("issues", Json.array(issues))
                .end());
    }

    private Response duplicatesCancel() {
        Scan running = scan.get();
        if (running != null) {
            running.cancelled = true;
        }
        return duplicatesStatus();
    }

    /**
     * Наборы вместе со слотами и тем, какие из них мод уже закрыл: по этому выбирают, куда
     * импортировать. Наборы самого мода идут сюда же с пометкой own — без них вкладка импорта
     * расходилась с вкладкой покрытия: там свой набор виден и отмечен покрытым, а тут его не было
     * и дополнить его было нечем.
     */
    private Response sets() throws IOException {
        if (!session.ready()) {
            return Response.error("сначала выберите игру и мод");
        }
        PortraitData mod = new PortraitData();
        readModAndCompanions().values().forEach(mod::mergeFrom);

        List<String> sets = new ArrayList<>();
        Set<String> vanilla = new java.util.LinkedHashSet<>();
        for (PortraitSet set : PortraitScanner.readPortraitSets(session.gameDir())) {
            vanilla.add(set.name());
            sets.add(setJson(set, mod, false));
        }
        // дополнять можно только сам мод: планы пишутся в него, чужие папки утилита не правит
        for (PortraitSet set : PortraitScanner.readPortraitSets(session.modDir())) {
            if (!vanilla.contains(set.name())) {
                sets.add(setJson(set, mod, true));
            }
        }
        return Response.json(Json.object().raw("sets", Json.array(sets)).end());
    }

    private String setJson(PortraitSet set, PortraitData mod, boolean own) {
        List<String> slots = new ArrayList<>();
        int covered = 0;
        for (String slot : set.slots()) {
            boolean taken = mod.covers(slot);
            covered += taken ? 1 : 0;
            slots.add(Json.object().field("name", slot).field("covered", taken).end());
        }
        return Json.object()
                .field("name", set.name())
                .field("class", set.speciesClass())
                .field("total", set.slots().size())
                .field("covered", covered)
                .field("own", own)
                .raw("slots", Json.array(slots))
                .end();
    }

    /** Все слоты набора с превью: панель слотов должна показывать и закрытые, и пустые. */
    private Response setDetail(String name) throws IOException {
        if (!session.ready()) {
            return Response.error("сначала выберите игру и мод");
        }
        if (name == null) {
            return Response.error("нужно имя набора");
        }
        List<PortraitSet> sets = PortraitScanner.readPortraitSets(session.gameDir());
        for (Path dir : modAndCompanions()) {
            sets.addAll(PortraitScanner.readPortraitSets(dir));
        }
        PortraitSet set = null;
        for (PortraitSet candidate : sets) {
            if (candidate.name().equals(name)) {
                set = candidate;
                break;
            }
        }
        if (set == null) {
            return Response.error("набор не найден: " + name);
        }

        Map<Path, PortraitData> sources = readModAndCompanions();
        PortraitData mod = new PortraitData();
        sources.values().forEach(mod::mergeFrom);
        List<String> slots = new ArrayList<>();
        for (String slot : set.slots()) {
            List<String> previews = new ArrayList<>();
            int shown = 0;
            List<String> portraits = new ArrayList<>(mod.portraitsOf(slot));
            if (mod.textures.containsKey(slot)) {
                portraits.add(slot);
            }
            for (String portrait : portraits) {
                Path texture = texturePath(sources, portrait);
                if (texture == null || shown >= 24) {
                    continue;
                }
                shown++;
                previews.add(Json.object()
                        .field("name", portrait)
                        .field("path", texture.toString())
                        .end());
            }
            slots.add(Json.object()
                    .field("name", slot)
                    .field("covered", mod.covers(slot))
                    .field("count", portraits.size())
                    .raw("portraits", Json.array(previews))
                    .end());
        }
        return Response.json(Json.object()
                .field("name", set.name())
                .field("class", set.speciesClass())
                .raw("slots", Json.array(slots))
                .end());
    }

    private Response slot(String name) throws IOException {
        if (!session.ready()) {
            return Response.error("сначала выберите игру и мод");
        }
        if (name == null) {
            return Response.error("нужно имя слота");
        }
        Map<Path, PortraitData> sources = readModAndCompanions();
        PortraitData mod = new PortraitData();
        sources.values().forEach(mod::mergeFrom);
        List<String> portraits = new ArrayList<>();
        for (String portrait : mod.portraitsOf(name)) {
            Path texture = texturePath(sources, portrait);
            if (texture == null) {
                continue;
            }
            portraits.add(Json.object()
                    .field("name", portrait)
                    .field("texture", mod.textures.get(portrait))
                    .field("path", texture.toString())
                    .end());
        }
        return Response.json(Json.object()
                .field("slot", name)
                .field("covered", mod.covers(name))
                .field("default", mod.groupDefaults.get(name))
                .raw("portraits", Json.array(portraits))
                .end());
    }

    private Response planFill(String set, String slots) throws IOException {
        if (!session.ready()) {
            return Response.error("сначала выберите игру и мод");
        }
        if (set == null) {
            return Response.error("нужно имя набора");
        }
        List<String> only = slots == null || slots.isEmpty()
                ? List.of() : Arrays.asList(slots.split(","));
        ChangeSet plan = new SlotDistributor(session.gameDir(), session.modDir(), Session.FILE_PREFIX)
                .plan(set, only);
        return planResponse(plan);
    }

    private Response planFix() throws IOException {
        if (!session.ready()) {
            return Response.error("сначала выберите игру и мод");
        }
        return planResponse(new OverrideGenerator(session.gameDir(), session.modDir(), Session.FILE_PREFIX).plan());
    }

    /**
     * Чистка копий работает по последнему поиску: искать заново значило бы читать мод второй раз.
     *
     * @param only     пути копий через '|' — те пары, что отмечены в списке; пусто — все найденные
     * @param renumber "0" оставляет дырки в нумерации: правка выходит короче в разы
     */
    /** Уборка папок, которые движок принимает за ванильные: имя то же, регистр другой. */
    private Response planFolders() throws IOException {
        if (!session.ready()) {
            return Response.error("сначала выберите игру и мод");
        }
        return planResponse(new FolderClashFixer(session.gameDir(), session.modDir()).plan());
    }

    private Response planDuplicates(String only, String renumber) throws IOException {
        if (!session.ready()) {
            return Response.error("сначала выберите игру и мод");
        }
        Scan finished = scan.get();
        if (finished == null || !finished.finished) {
            return Response.error("сначала найдите дубликаты");
        }
        List<Issue> chosen = finished.issues;
        if (only != null && !only.isEmpty()) {
            List<String> wanted = Arrays.asList(only.split("\\|"));
            chosen = new ArrayList<>();
            for (Issue issue : finished.issues) {
                if (wanted.contains(issue.subject())) {
                    chosen.add(issue);
                }
            }
        }
        if (chosen.isEmpty()) {
            return Response.error("копий не выбрано");
        }
        Set<String> scripted = PortraitScanner.readScriptedPortraits(session.gameDir()).keySet();
        scripted = new java.util.LinkedHashSet<>(scripted);
        for (Path dir : modAndCompanions()) {
            scripted.addAll(PortraitScanner.readScriptedPortraits(dir).keySet());
        }
        return planResponse(new DuplicateCleaner(session.modDir(), scripted)
                .plan(chosen, !"0".equals(renumber)));
    }

    /**
     * @param files  выбранные имена файлов через '|'; пусто — берём всю папку
     * @param target что дополнять в режиме add: имя набора мода или имя уже закрытого слота
     * @param main   имя файла, помеченного главным: его портрет станет default слота и первым
     *               именем в списке набора. Обложки набора в игре нет — это оба её заменителя
     */
    private Response planImport(String from, String name, String slot, String files,
                                String mode, String speciesClass, String title, String target,
                                String main) throws IOException {
        if (!session.ready()) {
            return Response.error("сначала выберите игру и мод");
        }
        boolean fresh = "new".equals(mode);
        boolean append = "add".equals(mode);
        if (from == null || (slot == null && !fresh && !append)) {
            return Response.error("нужны from и slot");
        }
        if (append && (target == null || target.isBlank())) {
            return Response.error("нужно target: набор или слот, который дополняем");
        }
        // имя необязательно при замене: без него импортер подберёт его сам от слота
        List<String> only = files == null || files.isEmpty()
                ? List.of() : Arrays.asList(files.split("\\|"));
        Path sourceDir = Paths.get(from);
        // папку назвали для импорта — значит из неё можно показывать миниатюры в предпросмотре
        session.openForImport(sourceDir.toAbsolutePath().normalize());
        if (append) {
            return planResponse(new PortraitSetAppender(session.gameDir(), session.modDir(),
                    Session.FILE_PREFIX).plan(sourceDir, only, target, main));
        }
        PortraitSetImporter importer =
                new PortraitSetImporter(session.gameDir(), session.modDir(), Session.FILE_PREFIX);
        ChangeSet plan = fresh
                ? importer.planNewSet(sourceDir, only, name, speciesClass, title, main)
                : importer.plan(sourceDir, only, name, slot, main);
        return planResponse(plan);
    }

    /**
     * Очистка: снять сделанное модом. Чужие папки утилита не правит, поэтому чистится только сам
     * мод — слот, закрытый модом-компаньоном, останется закрытым, и план скажет об этом прямо.
     *
     * @param targets слоты или свои наборы мода через '|'
     * @param only    имена портретов через '|'; пусто — цель целиком
     */
    private Response planClean(String targets, String only) throws IOException {
        if (!session.ready()) {
            return Response.error("сначала выберите игру и мод");
        }
        if (targets == null || targets.isBlank()) {
            return Response.error("нужно указать, что очищать");
        }
        List<String> names = Arrays.asList(targets.split("\\|"));
        List<String> portraits = only == null || only.isEmpty()
                ? List.of() : Arrays.asList(only.split("\\|"));
        return planResponse(new PortraitSetCleaner(session.modDir()).plan(names, portraits));
    }

    private Response planResponse(ChangeSet plan) {
        return planResponse(plan, null);
    }

    /** @param base папка правки, если это не сам мод: пути в списке показываем относительно неё */
    private Response planResponse(ChangeSet plan, Path base) {
        Path root = base == null ? session.modDir() : base;
        List<String> changes = new ArrayList<>();
        for (Change change : plan.changes()) {
            changes.add(Json.object()
                    .field("kind", change.kind().name())
                    .field("target", root.relativize(change.target()).toString())
                    .field("exists", Files.exists(change.target()))
                    .field("preview", change.kind() == Change.Kind.WRITE_TEXT
                            ? shorten(change.text()) : String.valueOf(change.imageSource()))
                    // откуда возьмётся картинка: страница показывает её до записи в мод
                    .field("source", change.kind() == Change.Kind.WRITE_IMAGE && change.imageSource() != null
                            ? change.imageSource().toString() : null)
                    .raw("size", sizes(change))
                    .end());
        }
        String id = plan.isEmpty() ? null : session.remember(plan, base);
        return Response.json(Json.object()
                .field("id", id)
                .field("title", plan.title())
                .strings("notes", plan.notes())
                .raw("changes", Json.array(changes))
                .end());
    }

    /**
     * Размеры картинки до и после приведения к высоте портрета. Сколько пикселей увидит игра —
     * по имени файла не угадать, а из плана это единственное место, где ещё можно передумать.
     */
    private static String sizes(Change change) {
        if (change.kind() != Change.Kind.WRITE_IMAGE || change.imageSource() == null) {
            return "null";
        }
        return sizeOf(change.imageSource(), change.imageHeight());
    }

    /** @param wantedHeight высота, к которой картинку приведут; 0 — оставить как есть */
    private static String sizeOf(Path file, int wantedHeight) {
        try {
            int[] source = Images.sizeOf(file);
            int height = wantedHeight > 0 ? wantedHeight : source[1];
            return Json.object()
                    .field("width", source[0])
                    .field("height", source[1])
                    .field("targetWidth", Images.widthAtHeight(source[0], source[1], height))
                    .field("targetHeight", height)
                    .end();
        } catch (IOException e) {
            return "null";                               // формат не прочитался — покажем без цифр
        }
    }

    private static String shorten(String text) {
        return text.length() <= 4000 ? text : text.substring(0, 4000) + "\n… обрезано";
    }

    private Response apply(String id) throws IOException {
        if (!session.ready()) {
            return Response.error("сначала выберите игру и мод");
        }
        ChangeSet plan = id == null ? null : session.plan(id);
        if (plan == null) {
            return Response.error("план не найден — соберите его заново");
        }
        Applier.Result result = new Applier(session.base(id)).apply(plan);
        session.forget(id);
        scan.set(null);                                  // мод изменился: прошлый поиск копий устарел
        return Response.json(Json.object()
                .field("written", result.written)
                .field("deleted", result.deleted)
                .field("backup", result.backup == null ? null : result.backup.toString())
                .end());
    }

    /**
     * Точки отката: каждая правка складывает прежние версии и список сделанного. Мест два, и это
     * не прихоть — нарезка кладёт портреты рядом с листами, вне мода, и {@link Applier} ведёт её
     * бэкап там же. Читая один только мод, список молча терял бы всё, что записала нарезка.
     */
    private Response backups() throws IOException {
        if (!session.ready()) {
            return Response.error("сначала выберите игру и мод");
        }
        List<Applier.Point> found = new ArrayList<>();
        Map<String, Path> homeOf = new LinkedHashMap<>();
        for (Path home : backupHomes()) {
            for (Applier.Point point : new Applier(home).backups()) {
                found.add(point);
                homeOf.put(point.stamp, home);
            }
        }
        // свежее сверху по всему списку, а не по каждому месту отдельно: иначе точка нарезки
        // уехала бы в хвост под сотни модовых, и найти её было бы нечем
        found.sort(Comparator.comparing((Applier.Point point) -> point.stamp).reversed());
        List<String> points = new ArrayList<>();
        for (Applier.Point point : found) {
            points.add(Json.object()
                    .field("stamp", point.stamp)
                    .field("title", point.title)
                    .field("files", point.files)
                    .field("where", homeOf.get(point.stamp).toString())
                    .strings("entries", Applier.entries(point))
                    .end());
        }
        return Response.json(Json.object().raw("backups", Json.array(points)).end());
    }

    /**
     * Где искать точки отката: сам мод и папка, куда шла нарезка, — но только если она лежит вне
     * мода: под модом бэкап и так ведётся модом, и папка дала бы те же точки вторым списком.
     */
    private List<Path> backupHomes() {
        List<Path> homes = new ArrayList<>();
        Path mod = session.modDir().toAbsolutePath().normalize();
        homes.add(mod);
        String cut = session.settings().get("cutout-to");
        if (cut == null || cut.isBlank()) {
            return homes;
        }
        Path target = Paths.get(cut).toAbsolutePath().normalize();
        if (!target.startsWith(mod)) {
            homes.add(target);
        }
        return homes;
    }

    private Response restore(String stamp) throws IOException {
        if (!session.ready()) {
            return Response.error("сначала выберите игру и мод");
        }
        // ищем по тем же местам, что и список: точка нарезки лежит у своей папки, а не у мода
        for (Path home : backupHomes()) {
            Applier applier = new Applier(home);
            for (Applier.Point point : applier.backups()) {
                if (point.stamp.equals(stamp)) {
                    Applier.Result result = applier.restore(point.dir);
                    return Response.json(Json.object()
                            .field("restored", result.written)
                            .field("removed", result.deleted)
                            .end());
                }
            }
        }
        return Response.error("нет такой точки отката: " + stamp);
    }

    /**
     * Картинки папки, выбранной для импорта. Заодно эта папка становится единственной посторонней,
     * из которой разрешены миниатюры: иначе показать их было бы нельзя, а разрешать весь диск нельзя.
     */
    private Response images(String rawPath, String rawOffset, String rawLimit) throws IOException {
        if (rawPath == null || rawPath.isEmpty()) {
            return Response.error("нужен путь к папке");
        }
        Path dir = Paths.get(rawPath).toAbsolutePath().normalize();
        if (!Files.isDirectory(dir)) {
            return Response.error("не папка: " + dir);
        }
        List<Path> files = Images.listImages(dir);
        session.openForImport(dir);

        int limit = rawLimit == null ? PREVIEW_LIMIT : Math.max(1, Math.min(PREVIEW_LIMIT, Integer.parseInt(rawLimit)));
        int offset = rawOffset == null ? 0 : Math.max(0, Integer.parseInt(rawOffset));
        offset = offset >= files.size() ? 0 : offset;    // папка могла усохнуть между запросами
        List<String> shown = new ArrayList<>();
        for (Path file : files.subList(offset, Math.min(files.size(), offset + limit))) {
            shown.add(Json.object()
                    .field("name", file.getFileName().toString())
                    .field("path", file.toString())
                    .raw("size", sizeOf(file, Images.PORTRAIT_HEIGHT))
                    .end());
        }
        return Response.json(Json.object()
                .field("path", dir.toString())
                .field("total", files.size())
                .field("offset", offset)
                .raw("images", Json.array(shown))
                .end());
    }

    /** Миниатюра портрета. Отдаём только то, что лежит внутри выбранных игры и мода. */
    private Response thumb(String rawPath, String rawSize) throws IOException {
        if (!session.ready() || rawPath == null) {
            return Response.error("нет пути");
        }
        Path file = Paths.get(rawPath).toAbsolutePath().normalize();
        List<Path> allowed = modAndCompanions();
        allowed.add(session.gameDir());
        if (session.importDir() != null) {
            allowed.add(session.importDir());
        }
        boolean inside = allowed.stream().anyMatch(dir -> file.startsWith(dir.toAbsolutePath().normalize()));
        if (!inside) {
            return new Response(403, "text/plain", "вне разрешённых папок".getBytes(StandardCharsets.UTF_8));
        }
        if (!Files.isRegularFile(file)) {
            return new Response(404, "text/plain", "нет файла".getBytes(StandardCharsets.UTF_8));
        }
        int size = rawSize == null ? 160 : Math.max(32, Math.min(512, Integer.parseInt(rawSize)));
        byte[] png = Thumbs.get(file, size);
        return new Response(200, "image/png", png);
    }

    /** Листы, которые предстоит разобрать. Сам разбор идёт по одному — страница показывает ход. */
    private Response cutoutSheets(String from) throws IOException {
        if (from == null || from.isEmpty()) {
            return Response.error("нужен путь к папке");
        }
        Path dir = Paths.get(from).toAbsolutePath().normalize();
        if (!Files.isDirectory(dir)) {
            return Response.error("не папка: " + dir);
        }
        List<String> sheets = new ArrayList<>();
        for (Path file : Images.listImages(dir)) {
            sheets.add(Json.object()
                    .field("name", file.getFileName().toString())
                    .field("path", file.toString())
                    .end());
        }
        pieces.clear();                                  // прошлый разбор больше не показывают
        return Response.json(Json.object()
                .field("path", dir.toString())
                .raw("sheets", Json.array(sheets))
                .end());
    }

    /**
     * Разбирает один лист и запоминает вырезанное. Картинок на диске ещё нет: до записи в мод они
     * живут только здесь, а страница берёт их через {@code cutout/piece}.
     */
    private Response cutoutSheet(String path, String tolerance, String min, String holes,
                                 String engine) throws IOException {
        if (path == null || path.isEmpty()) {
            return Response.error("нужен путь к листу");
        }
        Path file = Paths.get(path).toAbsolutePath().normalize();
        double minPart = min == null ? Cutout.MIN_PART : Double.parseDouble(min);
        SheetCutter.Sheet sheet = "neural".equals(engine)
                ? SheetCutter.cutByModel(file, segmenter(), minPart)
                : SheetCutter.cut(file,
                tolerance == null ? SheetCutter.AUTO : Integer.parseInt(tolerance),
                minPart, !"0".equals(holes));

        List<String> cut = new ArrayList<>();
        // фигуры листа кладём одной пачкой: страница разбирает несколько листов разом, и если
        // их вставки перемешать, вытеснение старых начнёт выбрасывать куски листа, который
        // пользователь сейчас смотрит, а не целые старые листы
        synchronized (pieces) {
            for (SheetCutter.Piece piece : sheet.pieces) {
                pieces.put(piece.name, piece);
            }
        }
        for (SheetCutter.Piece piece : sheet.pieces) {
            cut.add(Json.object()
                    .field("name", piece.name)
                    .field("width", piece.image.getWidth())
                    .field("height", piece.image.getHeight())
                    .end());
        }
        return Response.json(Json.object()
                .field("name", file.getFileName().toString())
                .field("skipped", sheet.skipped)
                .field("tolerance", sheet.tolerance)
                .raw("pieces", Json.array(cut))
                .end());
    }

    /** Миниатюра вырезанной фигуры прямо из памяти: файла для неё пока не существует. */
    private Response cutoutPiece(String name, String rawSize) throws IOException {
        SheetCutter.Piece piece = name == null ? null : pieces.get(name);
        if (piece == null) {
            return new Response(404, "text/plain", "нет такой фигуры".getBytes(StandardCharsets.UTF_8));
        }
        int size = rawSize == null ? 160 : Math.max(32, Math.min(512, Integer.parseInt(rawSize)));
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        ImageIO.write(Images.thumbnail(piece.image, size), "png", buffer);
        return new Response(200, "image/png", buffer.toByteArray());
    }

    /**
     * Состояние нейросети. Она не встроена в приложение: модель и рантайм весят вместе почти три
     * сотни мегабайт, и нужны они не всем — тем, у кого листы разбираются заливкой, они ни к чему.
     */
    /**
     * Прогрев модели заранее, пока пользователь ещё выбирает листы. Первый настоящий лист иначе
     * платит и за подъём рантайма, и за первый тензор — секунды, в которые «ничего не происходит».
     * Отвечаем сразу; не скачана или уже поднята — прогревать нечего, и это не ошибка.
     */
    private Response modelWarm() {
        if (Models.ready() && brain.get() == null && warming.compareAndSet(false, true)) {
            Thread worker = new Thread(() -> {
                try {
                    // пустой кадр размером со вход модели: после него настоящий лист идёт без паузы
                    segmenter().mask(new BufferedImage(1024, 1024, BufferedImage.TYPE_INT_RGB));
                } catch (IOException | RuntimeException failed) {
                    // не прогрелось — первый лист поднимет модель сам, как раньше
                } finally {
                    warming.set(false);
                }
            }, "sps-model-warm");
            worker.setDaemon(true);
            worker.start();
        }
        return modelState();
    }

    private Response modelState() {
        Fetch fetch = download.get();
        return Response.json(Json.object()
                .field("ready", Models.ready())
                .field("warm", brain.get() != null && !warming.get())
                .field("megabytes", Models.weight() >> 20)
                .field("home", Models.home().toString())
                .field("downloading", fetch != null && !fetch.finished)
                .field("done", fetch == null ? 0 : fetch.done)
                .field("total", fetch == null ? 0 : fetch.total)
                .field("error", fetch == null ? null : fetch.error)
                .end());
    }

    /** Загрузка идёт в стороне: качать сотни мегабайт, держа страницу в ожидании ответа, нельзя. */
    private Response modelDownload() {
        Fetch running = download.get();
        if (running != null && !running.finished) {
            return modelState();
        }
        Fetch fetch = new Fetch();
        download.set(fetch);
        Thread worker = new Thread(() -> {
            try {
                Models.download(fetch);
            } catch (IOException failed) {
                fetch.error = String.valueOf(failed.getMessage());
            } finally {
                fetch.finished = true;
            }
        }, "sps-model-download");
        worker.setDaemon(true);
        worker.start();
        return modelState();
    }

    /**
     * Нейросеть, поднятая один раз на весь запуск. Подъём стоит секунды и сотни мегабайт памяти,
     * а зовут её то к одной фигуре, то к целой папке — держать её открытой дешевле, чем поднимать.
     */
    private Segmenter segmenter() throws IOException {
        Segmenter ready = brain.get();
        if (ready != null) {
            return ready;
        }
        if (!Models.ready()) {
            throw new IOException("нейросеть ещё не скачана");
        }
        synchronized (brain) {
            if (brain.get() == null) {
                brain.set(new Segmenter(Models.runtime(), Models.model()));
            }
        }
        return brain.get();
    }

    /**
     * Правка фигуры щелчком: убрать пятно, оставить только выбранное, вернуть стёртое.
     * <p>
     * Автоматика не отличит траву у ног от самой фигуры, а рамку листа — от её платья. Здесь это
     * решает человек, и решение стоит один щелчок. Прежнее состояние уходит в стопку отмены —
     * промахнуться мышью по картинке легко.
     */
    private Response cutoutEdit(String name, String mode, String rawX, String rawY,
                                String rawWidth, String rawHeight, String rawTolerance,
                                String rawPoints) throws IOException {
        SheetCutter.Piece piece = name == null ? null : pieces.get(name);
        if (piece == null) {
            return Response.error("фигура не найдена — разберите листы заново");
        }
        String what = mode == null ? "erase" : mode;
        // точка нужна только тем правкам, что идут от щелчка: нейросеть смотрит на фигуру целиком,
        // обводка приходит списком точек, а лист берётся весь
        boolean pointless = what.equals("neural") || what.equals("refine") || what.equals("whole")
                || what.startsWith("lasso");
        if ((rawX == null || rawY == null) && !pointless) {
            return Response.error("нужна точка");
        }
        int x = rawX == null ? 0 : Integer.parseInt(rawX);
        int y = rawY == null ? 0 : Integer.parseInt(rawY);
        int width = rawWidth == null ? 0 : Integer.parseInt(rawWidth);
        int height = rawHeight == null ? 0 : Integer.parseInt(rawHeight);
        int tolerance = rawTolerance == null ? Retouch.TOLERANCE : Integer.parseInt(rawTolerance);

        BufferedImage before = piece.image;
        int[] wasAt = {piece.x, piece.y};                // куда возвращаться, если правку отменят
        BufferedImage after;
        switch (what) {
            case "keep":
                after = settle(piece, Retouch.keep(before, x, y));
                break;
            case "restore":
                after = Retouch.restore(before, Images.read(piece.sheet), piece.x, piece.y,
                        x, y, tolerance);
                break;
            case "neural":
                after = settle(piece, neural(piece));
                break;
            case "refine":
                after = settle(piece, segmenter().refine(before, NEURAL_CUT));
                break;
            case "whole":
                after = whole(piece);
                break;
            case "lasso":
                after = settle(piece, Retouch.lasso(before, points(rawPoints), true));
                break;
            case "lasso-wipe":
                after = settle(piece, Retouch.lasso(before, points(rawPoints), false));
                break;
            case "crop":
                after = settle(piece, Retouch.crop(before, x, y, width, height));
                break;
            case "wipe":
                after = settle(piece, Retouch.wipe(before, x, y, width, height));
                break;
            default:
                after = settle(piece, Retouch.erase(before, x, y, tolerance));
                break;
        }
        history.computeIfAbsent(name, key -> new ArrayDeque<>()).push(before);
        undoShift.computeIfAbsent(name, key -> new ArrayDeque<>()).push(wasAt);
        while (history.get(name).size() > UNDO_DEPTH) {
            history.get(name).removeLast();
            undoShift.get(name).removeLast();
        }
        piece.image = after;
        return Response.json(pieceJson(piece));
    }

    /**
     * Перерезает одну фигуру нейросетью — ту, что вышла плохо.
     * <p>
     * Гонять модель по всей папке ради двух неудачных листов незачем: заливка справляется быстрее и
     * почти всегда достаточно хорошо. А вот когда персонаж стоит в вихре эффектов или на
     * нарисованном заднике, помогает только модель — и вызвать её можно на одну эту фигуру.
     * Смотрит она на кусок листа с запасом: обрезанное заливкой лишнее ей вернуть неоткуда.
     */
    /**
     * Возвращает фигуре весь лист.
     * <p>
     * Деление листа на фигуры происходит до того, как за него берётся человек, и ошибку этого
     * деления из обрезанного куска потом не исправить: персонаж, разрезанный пополам, ушёл в две
     * картинки, а голова, оставшаяся отдельным пятном, — вообще неизвестно куда. Отсюда возврат к
     * листу: он даёт заново всё, что там было, и уже на нём работают и нейросеть, и обводка.
     */
    private static BufferedImage whole(SheetCutter.Piece piece) throws IOException {
        BufferedImage sheet = Images.read(piece.sheet);
        BufferedImage opaque = new BufferedImage(sheet.getWidth(), sheet.getHeight(),
                BufferedImage.TYPE_INT_ARGB);
        opaque.createGraphics().drawImage(sheet, 0, 0, null);
        piece.x = 0;
        piece.y = 0;
        return opaque;
    }

    private static int[] points(String raw) {
        if (raw == null || raw.isBlank()) {
            return new int[0];
        }
        String[] parts = raw.split(",");
        int[] points = new int[parts.length];
        for (int at = 0; at < parts.length; at++) {
            points[at] = Integer.parseInt(parts[at].trim());
        }
        return points;
    }

    private BufferedImage neural(SheetCutter.Piece piece) throws IOException {
        BufferedImage sheet = Images.read(piece.sheet);
        int margin = Math.max(16, Math.max(piece.image.getWidth(), piece.image.getHeight()) / 10);
        int left = Math.max(0, piece.x - margin);
        int top = Math.max(0, piece.y - margin);
        int right = Math.min(sheet.getWidth(), piece.x + piece.image.getWidth() + margin);
        int bottom = Math.min(sheet.getHeight(), piece.y + piece.image.getHeight() + margin);
        BufferedImage around = sheet.getSubimage(left, top, right - left, bottom - top);

        BufferedImage cut = segmenter().cut(around, NEURAL_CUT);
        piece.x = left;                                  // фигуру заново взяли с этого места листа
        piece.y = top;
        return cut;
    }

    /**
     * Обрезает опустевшие поля и запоминает, насколько фигура при этом сдвинулась внутри листа:
     * иначе «вернуть» брало бы краску не оттуда.
     */
    private static BufferedImage settle(SheetCutter.Piece piece, BufferedImage edited) {
        int[] box = Retouch.bounds(edited);
        if (box == null) {
            return edited;                               // стёрли всё — двигать нечего
        }
        piece.x += box[0];
        piece.y += box[1];
        return edited.getSubimage(box[0], box[1], box[2], box[3]);
    }

    /**
     * Делит фигуру на отдельные — по обводке или по тому, что уже не соприкасается.
     * <p>
     * Слипшихся персонажей приходится расселять именно здесь: пока они в одной картинке, портрет
     * из них не сделать. С обводкой отделяется тот, кого обвели; без неё — всё, что после правок
     * распалось на несвязанные части. Исходная фигура при этом остаётся: из неё ещё будут доставать
     * соседа, а лишнее в конце просто не отмечают.
     *
     * @param rawPoints обводка вокруг одного персонажа; пусто — делить по связности
     */
    private Response cutoutSplit(String name, String rawPoints, String min) {
        SheetCutter.Piece piece = name == null ? null : pieces.get(name);
        if (piece == null) {
            return Response.error("фигура не найдена — разберите листы заново");
        }
        List<String> born = new ArrayList<>();
        int[] points = points(rawPoints);
        if (points.length >= 6) {
            BufferedImage cut = Retouch.lasso(piece.image, points, true);
            int[] box = Retouch.bounds(cut);
            if (box == null) {
                return Response.error("внутри обводки ничего нет");
            }
            born.add(add(piece, cut.getSubimage(box[0], box[1], box[2], box[3]),
                    piece.x + box[0], piece.y + box[1]));
        } else {
            double minPart = min == null ? Cutout.MIN_PART : Double.parseDouble(min);
            List<Cutout.Part> parts = Cutout.parts(piece.image, minPart);
            if (parts.size() < 2) {
                return Response.error("фигура пока цельная, делить нечего");
            }
            for (Cutout.Part part : parts) {
                born.add(add(piece, part.image, piece.x + part.x, piece.y + part.y));
            }
        }
        List<String> made = new ArrayList<>();
        for (String child : born) {
            made.add(pieceJson(pieces.get(child)));
        }
        return Response.json(Json.object()
                .field("from", name)
                .raw("pieces", Json.array(made))
                .end());
    }

    /** Новая фигура рядом с прежней: имя получает букву, чтобы не спорить с нумерацией листа. */
    private String add(SheetCutter.Piece parent, BufferedImage image, int x, int y) {
        String base = parent.name.replaceFirst("\\.png$", "");
        for (char letter = 'a'; letter <= 'z'; letter++) {
            String name = base + "_" + letter + ".png";
            if (!pieces.containsKey(name)) {
                pieces.put(name, SheetCutter.piece(name, image, parent.sheet, x, y));
                return name;
            }
        }
        throw new IllegalStateException("слишком много частей у " + parent.name);
    }

    private Response cutoutUndo(String name) {
        SheetCutter.Piece piece = name == null ? null : pieces.get(name);
        Deque<BufferedImage> stack = name == null ? null : history.get(name);
        if (piece == null || stack == null || stack.isEmpty()) {
            return Response.error("отменять нечего");
        }
        piece.image = stack.pop();
        int[] shift = undoShift.get(name).pop();
        piece.x = shift[0];                              // вместе с картинкой отменяем и сдвиг
        piece.y = shift[1];
        return Response.json(pieceJson(piece));
    }

    private String pieceJson(SheetCutter.Piece piece) {
        return Json.object()
                .field("name", piece.name)
                .field("width", piece.image.getWidth())
                .field("height", piece.image.getHeight())
                .field("undo", history.getOrDefault(piece.name, new ArrayDeque<>()).size())
                .end();
    }

    /** @param chosen имена отмеченных фигур через '|'; пусто — всё, что нашлось */
    private Response planCutout(String to, String chosen) {
        if (!session.ready()) {
            return Response.error("сначала выберите игру и мод");
        }
        if (to == null || to.isEmpty()) {
            return Response.error("нужна папка, куда сложить портреты");
        }
        List<String> wanted = chosen == null || chosen.isEmpty()
                ? new ArrayList<>(pieces.keySet()) : Arrays.asList(chosen.split("\\|"));
        List<SheetCutter.Piece> ready = new ArrayList<>();
        for (String name : wanted) {
            SheetCutter.Piece piece = pieces.get(name);
            if (piece != null) {
                ready.add(piece);
            }
        }
        if (ready.isEmpty()) {
            return Response.error("не выбрано ни одной фигуры");
        }
        Path target = Paths.get(to).toAbsolutePath().normalize();
        // папку можно назвать любую, поэтому и откат ведём от неё: под модом это его же бэкап
        Path base = target.startsWith(session.modDir().toAbsolutePath().normalize())
                ? session.modDir() : target;
        session.openForImport(target);                   // оттуда сразу пойдёт импорт в набор
        return planResponse(SheetCutter.plan(ready, target), base);
    }

    /** Кэш миниатюр: сетка из тысяч портретов иначе перегружает и диск, и браузер. */
    static class Thumbs {
        private static final Path CACHE = Paths.get(System.getProperty("java.io.tmpdir"), "sps-thumbs");

        static byte[] get(Path file, int size) throws IOException {
            String key = Images.contentHash(file);
            Path cached = key == null ? null : CACHE.resolve(key + "-" + size + ".png");
            if (cached != null && Files.isRegularFile(cached)) {
                return Files.readAllBytes(cached);
            }
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            ImageIO.write(Images.thumbnail(Images.read(file), size), "png", buffer);
            byte[] png = buffer.toByteArray();
            if (cached != null) {
                Files.createDirectories(CACHE);
                Files.write(cached, png);
            }
            return png;
        }
    }
}
