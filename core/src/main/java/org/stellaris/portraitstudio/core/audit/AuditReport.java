package org.stellaris.portraitstudio.core.audit;

import java.util.ArrayList;
import java.util.List;

/** Результат проверки мода: покрытие слотов и найденные проблемы. */
public class AuditReport {
    private final List<SetCoverage> coverage = new ArrayList<>();
    private final List<Issue> issues = new ArrayList<>();
    private int modPerSlot;
    private int animatedSlots;
    private int vanillaModels;
    private int vanillaOutfits;

    /** Базовых моделей в игре: на них и держится ванильный портрет. */
    public int vanillaModels() {
        return vanillaModels;
    }

    /** Наборов одежды к ним: одна модель показывается в костюме правителя, учёного, адмирала. */
    public int vanillaOutfits() {
        return vanillaOutfits;
    }

    void vanillaLooks(int models, int outfits) {
        this.vanillaModels = models;
        this.vanillaOutfits = outfits;
    }

    private int playableSets;
    private SetLooks typical;
    private SetLooks richest;

    /**
     * Сколько разных обликов даёт один набор: лица, помноженные на наряды, которыми их переодевают.
     * Держим вместе с именем набора — три медианы по отдельности не сошлись бы в произведение.
     */
    public static class SetLooks {
        public final String set;
        public final int faces;
        public final int outfits;

        SetLooks(String set, int faces, int outfits) {
            this.set = set;
            this.faces = faces;
            this.outfits = outfits;
        }

        public int looks() {
            return faces * outfits;
        }
    }

    /** Наборов, которые игрок выбирает в конструкторе империи. */
    public int playableSets() {
        return playableSets;
    }

    /** Набор с медианным разнообразием: на него и похоже большинство. */
    public SetLooks typicalSet() {
        return typical;
    }

    /** Самый богатый набор: верхняя планка того, что даёт игра. */
    public SetLooks richestSet() {
        return richest;
    }

    void looksPerSet(int sets, SetLooks typical, SetLooks richest) {
        this.playableSets = sets;
        this.typical = typical;
        this.richest = richest;
    }

    /** Медиана числа портретов в слоте, закрытом модом: насколько разнообразен выбор внутри слота. */
    public int modPerSlot() {
        return modPerSlot;
    }

    /**
     * Слоты, за которыми в игре стоит анимированная модель, а не картинка. Считать их портреты
     * поштучно бессмысленно: у одной модели мимика и несколько состояний, счёта картинок там нет.
     */
    public int animatedSlots() {
        return animatedSlots;
    }

    void portraitsPerSlot(int mod, int animated) {
        this.modPerSlot = mod;
        this.animatedSlots = animated;
    }

    public List<SetCoverage> coverage() {
        return coverage;
    }

    public List<Issue> issues() {
        return issues;
    }

    public int totalSlots() {
        int total = 0;
        for (SetCoverage set : coverage) {
            total += set.total();
        }
        return total;
    }

    public int coveredSlots() {
        int covered = 0;
        for (SetCoverage set : coverage) {
            covered += set.covered();
        }
        return covered;
    }

    public List<Issue> issuesOf(Issue.Type type) {
        List<Issue> found = new ArrayList<>();
        for (Issue issue : issues) {
            if (issue.type() == type) {
                found.add(issue);
            }
        }
        return found;
    }

    /** Проблемы, из-за которых мод молча показывает ваниль. */
    public int blockingIssues() {
        int count = 0;
        for (Issue issue : issues) {
            if (issue.type().fixable() || issue.type() == Issue.Type.BROKEN_TEXTURE) {
                count++;
            }
        }
        return count;
    }
}
