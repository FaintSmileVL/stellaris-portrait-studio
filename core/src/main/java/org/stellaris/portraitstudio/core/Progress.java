package org.stellaris.portraitstudio.core;

/**
 * Ход долгой работы. Ядро ничего не знает ни про интерфейс, ни про консоль: оно только сообщает,
 * сколько сделано, и спрашивает, не пора ли остановиться.
 */
public interface Progress {
    /** Когда за ходом никто не следит: считаем до конца и молча. */
    Progress NONE = (done, total) -> {
    };

    void step(int done, int total);

    default boolean cancelled() {
        return false;
    }
}
