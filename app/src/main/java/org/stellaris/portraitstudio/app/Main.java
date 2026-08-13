package org.stellaris.portraitstudio.app;

import java.io.IOException;

/**
 * Точка входа. Без аргументов поднимает интерфейс в браузере, с подкомандой работает как CLI —
 * одна программа, два режима.
 */
public class Main {
    public static void main(String[] args) throws Exception {
        if (args.length == 0 || args[0].equals("serve")) {
            serve(args);
            return;
        }
        int exitCode = new Cli().run(args);
        System.exit(exitCode);
    }

    private static void serve(String[] args) throws IOException {
        int port = 0;                                    // 0 — свободный порт выберет система
        boolean openBrowser = true;
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--port") && i + 1 < args.length) {
                port = Integer.parseInt(args[++i]);
            } else if (args[i].equals("--no-browser")) {
                openBrowser = false;
            }
        }

        Server server = new Server();
        String url = server.start(port);
        System.out.println("Stellaris Portrait Studio");
        System.out.println("Открыто: " + url);
        System.out.println("Закройте это окно, чтобы остановить приложение.");
        if (openBrowser) {
            server.openBrowser(url);
        }
        Runtime.getRuntime().addShutdownHook(new Thread(server::stop));
    }
}
