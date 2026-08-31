package org.stellaris.portraitstudio.core.audit;

/**
 * Найденная проблема мода. Тип задаёт, как её объяснить и чем чинить — тексты живут в интерфейсе,
 * ядро отдаёт только факты.
 */
public class Issue {
    /**
     * Насколько это плохо. Ошибка — задуманное не работает вовсе; предупреждение — работает, но не
     * так, как рассчитывал автор; сведения — так и должно быть, и сказано только чтобы не искали.
     */
    public enum Severity {ERROR, WARNING, INFO}

    public enum Type {
        /** texturefile указывает на файл, которого нет: портрет не отрисуется. */
        BROKEN_TEXTURE(Severity.ERROR, false),
        /** Ванильный портрет задан 3D-моделью, а мод дописал texturefile: картинка не дойдёт. */
        TEXTURE_OVER_ENTITY(Severity.ERROR, true),
        /** Группа ссылается на портрет, которого нет ни в моде, ни в игре. */
        DANGLING_REFERENCE(Severity.ERROR, false),
        /**
         * У класса вида нет списка имён: игра вылетает при создании галактики, как только
         * появится вид этого класса с {@code name = random} — падшая империя или анклав.
         */
        SPECIES_CLASS_WITHOUT_NAMES(Severity.ERROR, false),
        /** Набор портретов перечисляет имя, которого нет ни портретом, ни группой. */
        SET_REFERENCES_NOTHING(Severity.ERROR, false),
        /** Мод объявляет то же, что уже объявила игра, но своим файлом: движок отбросит повтор. */
        DUPLICATE_OF_VANILLA(Severity.WARNING, false),
        /** Папка картинок отличается от ванильной только регистром: движок удваивает ваниль. */
        FOLDER_CLASHES_WITH_VANILLA(Severity.WARNING, true),
        /** Список задан через add: ванильные портреты остаются в выборе рядом с вашими. */
        ADD_INSTEAD_OF_SET(Severity.WARNING, true),
        /** Ванильный default группы не перекрыт — в превью останется ваниль, но выбор уже ваш. */
        VANILLA_PREVIEW(Severity.WARNING, true),
        /** Разные имена портретов ведут на одинаковые по содержимому картинки. */
        DUPLICATE_IMAGE(Severity.WARNING, false),
        /** Группа не слот, не ванильное имя и никем не зовётся: игра её не покажет. */
        ORPHAN_GROUP(Severity.WARNING, false),
        /** Имя группы совпадает с ванильным портретом: так его и подменяют, это норма. */
        GROUP_OVERRIDES_VANILLA(Severity.INFO, false),
        /** Группа вне слотов, но её имя зовёт скрипт — прескриптованные империи, события. */
        GROUP_CALLED_BY_SCRIPT(Severity.INFO, false);

        private final Severity severity;
        private final boolean fixable;

        Type(Severity severity, boolean fixable) {
            this.severity = severity;
            this.fixable = fixable;
        }

        public Severity severity() {
            return severity;
        }

        /** Умеет ли утилита починить это сама. */
        public boolean fixable() {
            return fixable;
        }
    }

    private final Type type;
    private final String subject;
    private final String detail;

    public Issue(Type type, String subject, String detail) {
        this.type = type;
        this.subject = subject;
        this.detail = detail;
    }

    public Type type() {
        return type;
    }

    /** Имя портрета, группы или файла, о котором речь. */
    public String subject() {
        return subject;
    }

    /** Уточнение: путь, ванильное имя, вторая копия картинки. */
    public String detail() {
        return detail;
    }

    @Override
    public String toString() {
        return type + ": " + subject + (detail == null ? "" : " (" + detail + ")");
    }
}
