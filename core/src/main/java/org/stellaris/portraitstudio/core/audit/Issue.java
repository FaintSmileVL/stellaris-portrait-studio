package org.stellaris.portraitstudio.core.audit;

/**
 * Найденная проблема мода. Тип задаёт, как её объяснить и чем чинить — тексты живут в интерфейсе,
 * ядро отдаёт только факты.
 */
public class Issue {
    public enum Type {
        /** texturefile указывает на файл, которого нет. */
        BROKEN_TEXTURE(false),
        /** Ванильный портрет задан 3D-моделью, а мод дописал texturefile: картинка не дойдёт. */
        TEXTURE_OVER_ENTITY(true),
        /** Ванильный default группы не перекрыт — в превью останется ваниль. */
        VANILLA_PREVIEW(true),
        /** Список задан через add: ванильные портреты остаются в выборе. */
        ADD_INSTEAD_OF_SET(true),
        /** Группа ссылается на портрет, которого нет ни в моде, ни в игре. */
        DANGLING_REFERENCE(false),
        /** Имя группы совпадает с ванильным портретом: так его и подменяют, это норма. */
        GROUP_OVERRIDES_VANILLA(false),
        /** Группа вне слотов, но её имя зовёт скрипт — прескриптованные империи, события. */
        GROUP_CALLED_BY_SCRIPT(false),
        /** Группа не слот, не ванильное имя и никем не зовётся: игра её не покажет. */
        ORPHAN_GROUP(false),
        /** Разные имена портретов ведут на одинаковые по содержимому картинки. */
        DUPLICATE_IMAGE(false);

        private final boolean fixable;

        Type(boolean fixable) {
            this.fixable = fixable;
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
