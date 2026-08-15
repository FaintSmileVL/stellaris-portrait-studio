package org.stellaris.portraitstudio.app;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.UnknownHostException;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Сокет и так открыт только на петлевом адресе, но браузер способен постучаться в него со страницы
 * любого сайта — и, если тот подставит свой DNS, под именем вроде {@code 127.0.0.1.example.com}.
 * Здесь проверяется, что такое имя за своё не сходит.
 */
class GuardTest {
    private static final String TOKEN = "0123456789abcdef";

    private final Guard guard = new Guard(TOKEN, 8800);

    @Test
    void пускаетСвойЖеБраузер() throws UnknownHostException {
        assertTrue(guard.allows(TOKEN, "127.0.0.1:8800", null, loopback()));
        assertTrue(guard.allows(TOKEN, "localhost:8800", "http://127.0.0.1:8800", loopback()));
        assertTrue(guard.allows(TOKEN, "127.0.0.1:8800", "", loopback()), "пустой Origin — не чужой");
    }

    @Test
    void неПускаетБезВерногоТокена() throws UnknownHostException {
        assertFalse(guard.allows(null, "127.0.0.1:8800", null, loopback()));
        assertFalse(guard.allows("", "127.0.0.1:8800", null, loopback()));
        assertFalse(guard.allows("0123456789abcde", "127.0.0.1:8800", null, loopback()));
        assertFalse(guard.allows(TOKEN + "0", "127.0.0.1:8800", null, loopback()));
    }

    /** Имя, начинающееся как наше: сравнение по началу строки пропустило бы его. */
    @Test
    void неПринимаетЧужоеИмяПохожееНаПетлевое() throws UnknownHostException {
        assertFalse(guard.allows(TOKEN, "127.0.0.1.example.com:8800", null, loopback()));
        assertFalse(guard.allows(TOKEN, "localhost.example.com:8800", null, loopback()));
        assertFalse(guard.allows(TOKEN, "example.com", null, loopback()));
        assertFalse(guard.allows(TOKEN, null, null, loopback()));
    }

    @Test
    void неПринимаетЧужойOrigin() throws UnknownHostException {
        assertFalse(guard.allows(TOKEN, "127.0.0.1:8800", "http://evil.example", loopback()));
        assertFalse(guard.allows(TOKEN, "127.0.0.1:8800", "http://127.0.0.1.evil.example", loopback()));
        assertFalse(guard.allows(TOKEN, "127.0.0.1:8800", "http://127.0.0.1:9999", loopback()),
                "чужой порт — чужая страница");
    }

    @Test
    void неПринимаетЧужойПортВHost() throws UnknownHostException {
        assertFalse(guard.allows(TOKEN, "127.0.0.1:9999", null, loopback()));
        assertFalse(guard.allows(TOKEN, "127.0.0.1", null, loopback()), "порт не назван, а он не 80");
    }

    @Test
    void неПринимаетЗапросИзвнеПетли() throws UnknownHostException {
        assertFalse(guard.allows(TOKEN, "127.0.0.1:8800", null, InetAddress.getByName("192.168.0.14")));
        assertFalse(guard.allows(TOKEN, "127.0.0.1:8800", null, null));
    }

    private static InetAddress loopback() throws UnknownHostException {
        return InetAddress.getByName("127.0.0.1");
    }
}
