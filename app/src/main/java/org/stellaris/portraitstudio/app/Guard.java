package org.stellaris.portraitstudio.app;

import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;

/**
 * Кого пускать к API.
 * <p>
 * Сокет открыт только на петлевом адресе, так что из сети сюда не достучаться. Но браузер — сосед
 * особый: страница любого сайта может слать запросы на localhost, а через подставленный DNS —
 * ещё и с таким именем, какое захочет. Поэтому запрос проходит, только если сошлось всё сразу:
 * секрет этого запуска, петлевой адрес отправителя и наши собственные Host и Origin.
 */
final class Guard {
    /** Имена, под которыми к нам обращается свой же браузер. */
    private static final Set<String> OURS = Set.of("127.0.0.1", "localhost", "[::1]", "::1");

    private final byte[] token;
    private final int port;

    Guard(String token, int port) {
        this.token = token.getBytes(StandardCharsets.UTF_8);
        this.port = port;
    }

    boolean allows(String provided, String host, String origin, InetAddress from) {
        if (from == null || !from.isLoopbackAddress()) {
            return false;                                // до сюда не должно доходить, но пусть
        }
        if (provided == null
                || !MessageDigest.isEqual(token, provided.getBytes(StandardCharsets.UTF_8))) {
            return false;
        }
        return isOurs(host) && (origin == null || origin.isBlank() || isOurOrigin(origin));
    }

    /**
     * Заголовок Host должен называть нас целиком, а не начинаться похоже: имя вида
     * {@code 127.0.0.1.example.com} чужому сайту ничего не стоит, и сравнение по началу строки
     * его бы пропустило.
     */
    private boolean isOurs(String host) {
        if (host == null) {
            return false;
        }
        int colon = host.lastIndexOf(':');
        boolean bracketed = host.endsWith("]");          // адрес IPv6 целиком в скобках, без порта
        String name = colon < 0 || bracketed ? host : host.substring(0, colon);
        String said = colon < 0 || bracketed ? "" : host.substring(colon + 1);
        if (!OURS.contains(name)) {
            return false;
        }
        return said.isEmpty() ? port == 80 : said.equals(String.valueOf(port));
    }

    private boolean isOurOrigin(String origin) {
        try {
            URI uri = URI.create(origin.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || !scheme.equals("http") || host == null) {
                return false;
            }
            // URI отдаёт адрес IPv6 в скобках, а порт -1, когда его не написали
            return OURS.contains(host) && (uri.getPort() == port || (uri.getPort() == -1 && port == 80));
        } catch (IllegalArgumentException notAnAddress) {
            return false;
        }
    }
}
