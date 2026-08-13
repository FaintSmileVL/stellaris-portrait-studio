package org.stellaris.portraitstudio.app;

import org.stellaris.portraitstudio.core.GameLocator;
import org.stellaris.portraitstudio.core.ModEntry;
import org.stellaris.portraitstudio.core.PortraitData;
import org.stellaris.portraitstudio.core.PortraitScanner;
import org.stellaris.portraitstudio.core.PortraitSet;
import org.stellaris.portraitstudio.core.audit.AuditReport;
import org.stellaris.portraitstudio.core.audit.Auditor;
import org.stellaris.portraitstudio.core.audit.Issue;
import org.stellaris.portraitstudio.core.audit.SetCoverage;
import org.stellaris.portraitstudio.core.img.Images;
import org.stellaris.portraitstudio.core.ops.Applier;
import org.stellaris.portraitstudio.core.ops.Change;
import org.stellaris.portraitstudio.core.ops.ChangeSet;
import org.stellaris.portraitstudio.core.ops.OverrideGenerator;
import org.stellaris.portraitstudio.core.ops.PortraitSetImporter;
import org.stellaris.portraitstudio.core.ops.SlotDistributor;

import javax.imageio.ImageIO;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Обработчики API. Вся логика живёт в ядре, здесь только перевод в JSON и обратно. */
public class Api {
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

    private final Session session;

    public Api(Session session) {
        this.session = session;
    }

    public Response handle(String path, Map<String, String> query) throws IOException {
        switch (path) {
            case "locate":
                return locate();
            case "browse":
                return browse(query.get("path"));
            case "select":
                return select(query.get("game"), query.get("mod"));
            case "audit":
                return audit();
            case "duplicates":
                return duplicates();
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
            case "plan/import":
                return planImport(query.get("from"), query.get("name"), query.get("slot"));
            case "apply":
                return apply(query.get("id"));
            case "thumb":
                return thumb(query.get("path"), query.get("size"));
            default:
                return Response.error("неизвестный запрос: " + path);
        }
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

    private Response select(String game, String mod) {
        if (game == null || mod == null) {
            return Response.error("нужны game и mod");
        }
        Path gameDir = Paths.get(game);
        Path modDir = Paths.get(mod);
        if (!Files.isDirectory(gameDir.resolve(PortraitScanner.PORTRAIT_SETS_DIR))) {
            return Response.error("в папке игры нет common/portrait_sets");
        }
        if (!Files.isDirectory(modDir)) {
            return Response.error("папка мода не найдена");
        }
        session.select(gameDir, modDir);
        return Response.json(Json.object()
                .field("game", gameDir.toString())
                .field("mod", modDir.toString())
                .field("version", GameLocator.readGameVersion(gameDir))
                .end());
    }

    private Response audit() throws IOException {
        if (!session.ready()) {
            return Response.error("сначала выберите игру и мод");
        }
        AuditReport report = new Auditor(session.gameDir(), session.modDir()).run();

        List<String> coverage = new ArrayList<>();
        for (SetCoverage set : report.coverage()) {
            coverage.add(Json.object()
                    .field("set", set.set())
                    .field("class", set.speciesClass())
                    .field("covered", set.covered())
                    .field("total", set.total())
                    .strings("missing", set.missing())
                    .end());
        }
        List<String> issues = new ArrayList<>();
        for (Issue issue : report.issues()) {
            issues.add(Json.object()
                    .field("type", issue.type().name())
                    .field("subject", issue.subject())
                    .field("detail", issue.detail())
                    .field("fixable", issue.type().fixable())
                    .end());
        }
        return Response.json(Json.object()
                .field("covered", report.coveredSlots())
                .field("total", report.totalSlots())
                .raw("coverage", Json.array(coverage))
                .raw("issues", Json.array(issues))
                .end());
    }

    /** Поиск копий одной картинки под разными именами — отдельно, это чтение сотен мегабайт. */
    private Response duplicates() throws IOException {
        if (!session.ready()) {
            return Response.error("сначала выберите игру и мод");
        }
        List<String> issues = new ArrayList<>();
        for (Issue issue : new Auditor(session.gameDir(), session.modDir()).findDuplicateImages()) {
            issues.add(Json.object()
                    .field("type", issue.type().name())
                    .field("subject", issue.subject())
                    .field("detail", issue.detail())
                    .field("fixable", false)
                    .end());
        }
        return Response.json(Json.object().raw("issues", Json.array(issues)).end());
    }

    private Response sets() throws IOException {
        if (!session.ready()) {
            return Response.error("сначала выберите игру и мод");
        }
        List<String> sets = new ArrayList<>();
        for (PortraitSet set : PortraitScanner.readPortraitSets(session.gameDir())) {
            sets.add(Json.object()
                    .field("name", set.name())
                    .field("class", set.speciesClass())
                    .field("slots", set.slots().size())
                    .end());
        }
        return Response.json(Json.object().raw("sets", Json.array(sets)).end());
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
        sets.addAll(PortraitScanner.readPortraitSets(session.modDir()));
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

        PortraitData mod = PortraitScanner.readPortraits(session.modDir());
        List<String> slots = new ArrayList<>();
        for (String slot : set.slots()) {
            List<String> previews = new ArrayList<>();
            int shown = 0;
            List<String> portraits = new ArrayList<>(mod.portraitsOf(slot));
            if (mod.textures.containsKey(slot)) {
                portraits.add(slot);
            }
            for (String portrait : portraits) {
                String texture = mod.textures.get(portrait);
                if (texture == null || shown >= 24) {
                    continue;
                }
                shown++;
                previews.add(Json.object()
                        .field("name", portrait)
                        .field("path", session.modDir().resolve(texture).toString())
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
        PortraitData mod = PortraitScanner.readPortraits(session.modDir());
        List<String> portraits = new ArrayList<>();
        for (String portrait : mod.portraitsOf(name)) {
            String texture = mod.textures.get(portrait);
            if (texture == null) {
                continue;
            }
            portraits.add(Json.object()
                    .field("name", portrait)
                    .field("texture", texture)
                    .field("path", session.modDir().resolve(texture).toString())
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

    private Response planImport(String from, String name, String slot) throws IOException {
        if (!session.ready()) {
            return Response.error("сначала выберите игру и мод");
        }
        if (from == null || name == null || slot == null) {
            return Response.error("нужны from, name и slot");
        }
        ChangeSet plan = new PortraitSetImporter(session.modDir(), Session.FILE_PREFIX)
                .plan(Paths.get(from), name, slot);
        return planResponse(plan);
    }

    private Response planResponse(ChangeSet plan) {
        List<String> changes = new ArrayList<>();
        for (Change change : plan.changes()) {
            changes.add(Json.object()
                    .field("kind", change.kind().name())
                    .field("target", session.modDir().relativize(change.target()).toString())
                    .field("exists", Files.exists(change.target()))
                    .field("preview", change.kind() == Change.Kind.WRITE_TEXT
                            ? shorten(change.text()) : String.valueOf(change.imageSource()))
                    .end());
        }
        String id = plan.isEmpty() ? null : session.remember(plan);
        return Response.json(Json.object()
                .field("id", id)
                .field("title", plan.title())
                .strings("notes", plan.notes())
                .raw("changes", Json.array(changes))
                .end());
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
        Applier.Result result = new Applier(session.modDir()).apply(plan);
        session.forget(id);
        return Response.json(Json.object()
                .field("written", result.written)
                .field("deleted", result.deleted)
                .field("backup", result.backup == null ? null : result.backup.toString())
                .end());
    }

    /** Миниатюра портрета. Отдаём только то, что лежит внутри выбранных игры и мода. */
    private Response thumb(String rawPath, String rawSize) throws IOException {
        if (!session.ready() || rawPath == null) {
            return Response.error("нет пути");
        }
        Path file = Paths.get(rawPath).toAbsolutePath().normalize();
        if (!file.startsWith(session.modDir().toAbsolutePath().normalize())
                && !file.startsWith(session.gameDir().toAbsolutePath().normalize())) {
            return new Response(403, "text/plain", "вне разрешённых папок".getBytes(StandardCharsets.UTF_8));
        }
        if (!Files.isRegularFile(file)) {
            return new Response(404, "text/plain", "нет файла".getBytes(StandardCharsets.UTF_8));
        }
        int size = rawSize == null ? 160 : Math.max(32, Math.min(512, Integer.parseInt(rawSize)));
        byte[] png = Thumbs.get(file, size);
        return new Response(200, "image/png", png);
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
