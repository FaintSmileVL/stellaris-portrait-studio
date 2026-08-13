package org.stellaris.portraitstudio.core;

import java.net.URISyntaxException;
import java.nio.file.Path;
import java.nio.file.Paths;

/** Маленькие «игра» и «мод» в ресурсах: настоящую установку в CI не поднять. */
final class Fixtures {
    static Path game() {
        return root().resolve("game");
    }

    static Path mod() {
        return root().resolve("mod");
    }

    private static Path root() {
        try {
            return Paths.get(Fixtures.class.getResource("/fixtures").toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }
}
