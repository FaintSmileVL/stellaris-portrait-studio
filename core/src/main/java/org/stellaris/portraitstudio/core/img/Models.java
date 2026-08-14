package org.stellaris.portraitstudio.core.img;

import org.stellaris.portraitstudio.core.Progress;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

/**
 * Где лежит нейросеть и как её раздобыть.
 * <p>
 * Ни модель, ни рантайм в приложение не встроены: вместе они весят под три сотни мегабайт, и тащить
 * их в каждую сборку ради тех листов, где хватает обычной заливки, незачем. Поэтому качаются они
 * один раз в папку данных пользователя, а без них утилита просто работает как раньше.
 */
public final class Models {
    /** Модель обучена на рисованных персонажах — именно такие листы сюда и приносят. */
    public static final String MODEL = "isnet-anime.onnx";
    public static final String RUNTIME = "onnxruntime-1.20.0.jar";

    private static final String MODEL_URL =
            "https://github.com/danielgatis/rembg/releases/download/v0.0.0/isnet-anime.onnx";
    private static final String RUNTIME_URL = "https://repo1.maven.org/maven2/com/microsoft/"
            + "onnxruntime/onnxruntime/1.20.0/onnxruntime-1.20.0.jar";
    /** Размеры известны заранее: по ним видно и ход загрузки, и то, что файл докачан целиком. */
    private static final long MODEL_SIZE = 176069933L;
    private static final long RUNTIME_SIZE = 92987839L;

    private Models() {
    }

    /** Папка данных приложения: рядом с настройками пользователя, а не внутри мода. */
    public static Path home() {
        String appData = System.getenv("LOCALAPPDATA");
        if (appData != null && !appData.isBlank()) {
            return Paths.get(appData, "stellaris-portrait-studio");
        }
        String share = System.getenv("XDG_DATA_HOME");
        Path base = share != null && !share.isBlank()
                ? Paths.get(share) : Paths.get(System.getProperty("user.home"), ".local", "share");
        return base.resolve("stellaris-portrait-studio");
    }

    public static Path model() {
        return home().resolve(MODEL);
    }

    public static Path runtime() {
        return home().resolve(RUNTIME);
    }

    /** Готова ли нейросеть к работе: оба файла на месте и целиком. */
    public static boolean ready() {
        return complete(model(), MODEL_SIZE) && complete(runtime(), RUNTIME_SIZE);
    }

    /** Сколько всего весит загрузка — это стоит показать до того, как её начнут. */
    public static long weight() {
        long need = 0;
        need += complete(model(), MODEL_SIZE) ? 0 : MODEL_SIZE;
        need += complete(runtime(), RUNTIME_SIZE) ? 0 : RUNTIME_SIZE;
        return need;
    }

    /**
     * Качает недостающее. Файл сначала пишется рядом под временным именем и переезжает на место
     * целиком: оборванная загрузка не должна выглядеть как готовая модель.
     */
    public static void download(Progress progress) throws IOException {
        Files.createDirectories(home());
        long total = weight();
        long[] done = {0};
        if (!complete(model(), MODEL_SIZE)) {
            fetch(MODEL_URL, model(), progress, done, total);
        }
        if (!complete(runtime(), RUNTIME_SIZE)) {
            fetch(RUNTIME_URL, runtime(), progress, done, total);
        }
    }

    private static boolean complete(Path file, long size) {
        try {
            return Files.isRegularFile(file) && Files.size(file) == size;
        } catch (IOException unreadable) {
            return false;
        }
    }

    private static void fetch(String from, Path to, Progress progress, long[] done, long total)
            throws IOException {
        Path partial = to.resolveSibling(to.getFileName() + ".part");
        HttpURLConnection connection = (HttpURLConnection) new URL(from).openConnection();
        connection.setInstanceFollowRedirects(true);
        connection.setConnectTimeout(30_000);
        connection.setReadTimeout(60_000);
        try (InputStream in = connection.getInputStream();
             OutputStream out = Files.newOutputStream(partial)) {
            byte[] buffer = new byte[1 << 16];
            int read;
            while ((read = in.read(buffer)) > 0) {
                if (progress != null && progress.cancelled()) {
                    Files.deleteIfExists(partial);
                    return;
                }
                out.write(buffer, 0, read);
                done[0] += read;
                if (progress != null) {
                    // мегабайтами: шкала в байтах не влезает в int, а точность тут ни к чему
                    progress.step((int) (done[0] >> 20), (int) (total >> 20));
                }
            }
        } finally {
            connection.disconnect();
        }
        Files.move(partial, to, StandardCopyOption.REPLACE_EXISTING);
    }
}
