package org.stellaris.portraitstudio.app;

/**
 * Версия сборки. Берётся из манифеста jar — при запуске из среды разработки его нет, и тогда
 * честнее сказать «dev», чем показать версию, которой не существует.
 */
final class Version {
    private Version() {
    }

    static String current() {
        String version = Version.class.getPackage().getImplementationVersion();
        return version == null ? "dev" : version;
    }
}
