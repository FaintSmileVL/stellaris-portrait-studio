package org.stellaris.portraitstudio.core;

import org.junit.jupiter.api.Test;
import org.stellaris.portraitstudio.core.audit.AuditReport;
import org.stellaris.portraitstudio.core.audit.Auditor;
import org.stellaris.portraitstudio.core.audit.Issue;
import org.stellaris.portraitstudio.core.audit.SetCoverage;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Мод-фикстура содержит по одной ошибке каждого вида, которые движок никак не сообщает.
 */
class AuditorTest {
    private AuditReport report() throws IOException {
        return new Auditor(Fixtures.game(), Fixtures.mod()).run();
    }

    @Test
    void countsSlotsOfSetIgnoringDlcConditions() throws IOException {
        List<SetCoverage> coverage = report().coverage();

        assertEquals(2, coverage.size());
        SetCoverage mammalians = coverage.stream()
                .filter(entry -> entry.set().equals("mammalians")).findFirst().orElseThrow();
        assertEquals("MAM", mammalians.speciesClass());
        // mam1, mam4, mam9 — но не "Leviathans Story Pack" из условия conditional_portraits
        assertEquals(3, mammalians.total());
        assertEquals(3, mammalians.covered());

        // у пре-космического набора свои два слота; mam1 и mam4 из uplifted_portraits
        // принадлежат основному набору и второй раз здесь не считаются
        SetCoverage pre = coverage.stream()
                .filter(entry -> entry.set().equals("pre_mammalians")).findFirst().orElseThrow();
        assertEquals(2, pre.total());
    }

    @Test
    void countsHowManyPortraitsShareOneSlot() throws IOException {
        AuditReport report = report();

        // мод: две группы по два портрета и слот, закрытый прямой подменой текстуры
        assertEquals(2, report.modPerSlot());
        // за всеми тремя слотами набора в игре стоят модели, а не картинки
        assertEquals(3, report.animatedSlots());
        // пять портретов игры сделаны из четырёх моделей: mam4_f и mam4_m делят одну
        assertEquals(4, report.vanillaModels());
        // и переодеваются двумя наборами одежды; "no_texture" наборами не считается
        assertEquals(2, report.vanillaOutfits());
    }

    @Test
    void measuresWhatOneSetGivesThePlayer() throws IOException {
        AuditReport report = report();

        // в конструкторе империи доступен один набор — mammalians, три слота
        assertEquals(1, report.playableSets());
        assertEquals("mammalians", report.typicalSet().set);
        assertEquals(3, report.typicalSet().faces);
        // mam1 и mam4 одеты набором из трёх текстур, mam9 не одет вовсе: медиана 3
        assertEquals(3, report.typicalSet().outfits);
        assertEquals(9, report.typicalSet().looks());
        // набор один, поэтому он же и самый богатый
        assertEquals("mammalians", report.richestSet().set);
    }

    @Test
    void findsMissingImageFile() throws IOException {
        List<Issue> issues = report().issuesOf(Issue.Type.BROKEN_TEXTURE);
        assertEquals(1, issues.size());
        assertTrue(issues.get(0).detail().endsWith("nope.png"));
    }

    @Test
    void findsTextureAddedOverVanillaModel() throws IOException {
        List<Issue> issues = report().issuesOf(Issue.Type.TEXTURE_OVER_ENTITY);
        assertEquals(1, issues.size());
        assertEquals("mam9", issues.get(0).subject());
    }

    @Test
    void findsVanillaDefaultLeftInPreview() throws IOException {
        List<Issue> issues = report().issuesOf(Issue.Type.VANILLA_PREVIEW);
        assertEquals(1, issues.size());
        assertEquals("mam4", issues.get(0).subject());
        assertEquals("mam4_f", issues.get(0).detail());
    }

    @Test
    void findsAddInsteadOfSet() throws IOException {
        List<Issue> issues = report().issuesOf(Issue.Type.ADD_INSTEAD_OF_SET);
        assertEquals(1, issues.size());
        assertEquals("mam1", issues.get(0).subject());
    }

    @Test
    void findsReferenceToNothing() throws IOException {
        List<Issue> issues = report().issuesOf(Issue.Type.DANGLING_REFERENCE);
        assertEquals(1, issues.size());
        assertEquals("ghost_portrait", issues.get(0).subject());
    }

    @Test
    void doesNotComplainAboutGroupsThatMatchSlots() throws IOException {
        List<String> named = new ArrayList<>();
        for (Issue.Type type : List.of(Issue.Type.ORPHAN_GROUP, Issue.Type.GROUP_OVERRIDES_VANILLA,
                Issue.Type.GROUP_CALLED_BY_SCRIPT)) {
            report().issuesOf(type).forEach(issue -> named.add(issue.subject()));
        }
        assertFalse(named.contains("mam1"));
        assertFalse(named.contains("mam4"));
    }

    @Test
    void ratesByWhatBreaksRatherThanByWhatItCanFix() {
        // texturefile в никуда чинить нечем, но портрета не будет; add вместо set — ваниль просто
        // остаётся рядом, и это чинится: серьёзность и чинимость независимы
        assertEquals(Issue.Severity.ERROR, Issue.Type.BROKEN_TEXTURE.severity());
        assertFalse(Issue.Type.BROKEN_TEXTURE.fixable());
        assertEquals(Issue.Severity.WARNING, Issue.Type.ADD_INSTEAD_OF_SET.severity());
        assertTrue(Issue.Type.ADD_INSTEAD_OF_SET.fixable());
        assertEquals(Issue.Severity.INFO, Issue.Type.GROUP_OVERRIDES_VANILLA.severity());
    }

    @Test
    void tellsApartAGroupThatTakesOverAVanillaPortrait() throws IOException {
        List<Issue> issues = report().issuesOf(Issue.Type.GROUP_OVERRIDES_VANILLA);

        // mam12 — ванильный портрет вне наборов: одноимённая группа его подменяет, и это норма
        assertEquals(1, issues.size());
        assertEquals("mam12", issues.get(0).subject());
    }

    @Test
    void tellsApartAGroupThatAScriptAsksForByName() throws IOException {
        List<Issue> issues = report().issuesOf(Issue.Type.GROUP_CALLED_BY_SCRIPT);

        assertEquals(1, issues.size());
        assertEquals("pirates", issues.get(0).subject());
        assertTrue(issues.get(0).detail().endsWith("z_marauders.txt"),
                "надо показать файл, который зовёт имя: " + issues.get(0).detail());
    }

    @Test
    void keepsOnlyTrulyUnusedGroupsAsAProblem() throws IOException {
        List<Issue> issues = report().issuesOf(Issue.Type.ORPHAN_GROUP);

        assertEquals(1, issues.size());
        assertEquals("forgotten_group", issues.get(0).subject());
    }
}
