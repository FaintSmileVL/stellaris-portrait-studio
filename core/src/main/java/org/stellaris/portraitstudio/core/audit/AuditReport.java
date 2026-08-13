package org.stellaris.portraitstudio.core.audit;

import java.util.ArrayList;
import java.util.List;

/** Результат проверки мода: покрытие слотов и найденные проблемы. */
public class AuditReport {
    private final List<SetCoverage> coverage = new ArrayList<>();
    private final List<Issue> issues = new ArrayList<>();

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
