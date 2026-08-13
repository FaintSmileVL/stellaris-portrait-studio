package org.stellaris.portraitstudio.core;

import org.junit.jupiter.api.Test;
import org.stellaris.portraitstudio.core.audit.AuditReport;
import org.stellaris.portraitstudio.core.audit.Auditor;
import org.stellaris.portraitstudio.core.audit.Issue;
import org.stellaris.portraitstudio.core.audit.SetCoverage;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

        assertEquals(1, coverage.size());
        SetCoverage mammalians = coverage.get(0);
        assertEquals("MAM", mammalians.speciesClass());
        // mam1, mam4, mam9 — но не "Leviathans Story Pack" из условия conditional_portraits
        assertEquals(3, mammalians.total());
        assertEquals(3, mammalians.covered());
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
        assertEquals(0, report().issuesOf(Issue.Type.ORPHAN_GROUP).size());
    }
}
