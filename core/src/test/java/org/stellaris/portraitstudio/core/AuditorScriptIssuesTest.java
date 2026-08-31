package org.stellaris.portraitstudio.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.stellaris.portraitstudio.core.audit.AuditReport;
import org.stellaris.portraitstudio.core.audit.Auditor;
import org.stellaris.portraitstudio.core.audit.Issue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Проверки, оплаченные вылетом игры 30.08.2026. Мод завёл собственные классы падших империй и
 * анклавов, но имён видов им не написал — и игра падала при создании галактики, оставив в логе
 * одну строку про «Missing species names». Ни одна прежняя проверка этого не видела.
 */
class AuditorScriptIssuesTest {
    @TempDir
    Path game;
    @TempDir
    Path mod;

    @Test
    void видитКлассВидаБезСпискаИмён() throws IOException {
        write(game, "common/species_classes/00_classes.txt", "MAM = {\n\tarchetype = BIOLOGICAL\n}\n");
        write(game, "common/species_names/00_names.txt",
                "MAM = {\n\tsome = { name = SPEC_Some plural = SPEC_Some_pl name_list = \"MAM1\" }\n}\n");
        write(mod, "common/species_classes/Z_own.txt", "FAL_MECH = {\n\tarchetype = BIOLOGICAL\n}\n");

        List<Issue> found = issues(Issue.Type.SPECIES_CLASS_WITHOUT_NAMES);

        assertEquals(1, found.size(), "класс без имён ровно один");
        assertEquals("FAL_MECH", found.get(0).subject());
        assertEquals("Z_own.txt", found.get(0).detail(), "сказано, в каком файле искать");
        assertEquals(Issue.Severity.ERROR, Issue.Type.SPECIES_CLASS_WITHOUT_NAMES.severity(),
                "это не придирка: игра падает");
    }

    @Test
    void молчитЕслиИменаНаписаны() throws IOException {
        write(mod, "common/species_classes/Z_own.txt", "FAL_MECH = {\n\tarchetype = BIOLOGICAL\n}\n");
        write(mod, "common/species_names/Z_own_names.txt",
                "FAL_MECH = {\n\tag = { name = SPEC_Ag plural = SPEC_Ag_pl name_list = \"HUM1\" }\n}\n");

        assertTrue(issues(Issue.Type.SPECIES_CLASS_WITHOUT_NAMES).isEmpty());
    }

    /** Имена ванильных классов лежат в игре — переписывать их моду незачем. */
    @Test
    void ванильныйКлассИменамиИгрыСчитаетсяЗакрытым() throws IOException {
        write(game, "common/species_names/00_names.txt",
                "MAM = {\n\tsome = { name = SPEC_Some plural = SPEC_Some_pl name_list = \"MAM1\" }\n}\n");
        write(mod, "common/species_classes/Z_own.txt", "MAM = {\n\tarchetype = BIOLOGICAL\n}\n");

        assertTrue(issues(Issue.Type.SPECIES_CLASS_WITHOUT_NAMES).isEmpty());
    }

    @Test
    void видитНаборСсылающийсяВПустоту() throws IOException {
        write(mod, "common/portrait_sets/Z_own_sets.txt",
                "fal_mech = {\n\tspecies_class = FAL_MECH\n"
                        + "\tportraits = {\n\t\t\"fallen_empire_mech\"\n\t}\n}\n");

        List<Issue> found = issues(Issue.Type.SET_REFERENCES_NOTHING);

        assertEquals(1, found.size());
        assertEquals("fallen_empire_mech", found.get(0).subject());
        assertEquals("fal_mech", found.get(0).detail(), "назван набор, из которого ведёт ссылка");
    }

    @Test
    void наборСОбъявленнымПортретомПретензийНеВызывает() throws IOException {
        write(mod, "common/portrait_sets/Z_own_sets.txt",
                "fal_mech = {\n\tspecies_class = FAL_MECH\n"
                        + "\tportraits = {\n\t\t\"fallen_empire_mech\"\n\t}\n}\n");
        write(mod, PortraitScanner.PORTRAITS_DIR + "/Z_own.txt",
                "portraits = {\n\tfallen_empire_mech = { texturefile = \"gfx/x.png\" }\n}\n");

        assertTrue(issues(Issue.Type.SET_REFERENCES_NOTHING).isEmpty());
    }

    /** Копия ванильного блока под своим именем файла: работает, но лог полон «already exists». */
    @Test
    void видитПовторноеОбъявлениеВанильногоБлока() throws IOException {
        write(game, "common/solar_system_initializers/marauder_initializers.txt",
                "marauder_1_1 = {\n\tname = \"x\"\n}\n");
        write(mod, "common/solar_system_initializers/Z_marauder_initializers.txt",
                "marauder_1_1 = {\n\tname = \"y\"\n}\n");

        List<Issue> found = issues(Issue.Type.DUPLICATE_OF_VANILLA);

        assertEquals(1, found.size());
        assertEquals("marauder_1_1", found.get(0).subject());
        assertEquals("Z_marauder_initializers.txt", found.get(0).detail());
    }

    /** Файл с ванильным именем заменяет ванильный целиком — повтора нет, и говорить не о чем. */
    @Test
    void одноимённыйФайлЗаменойНеСчитается() throws IOException {
        write(game, "common/solar_system_initializers/marauder_initializers.txt",
                "marauder_1_1 = {\n\tname = \"x\"\n}\n");
        write(mod, "common/solar_system_initializers/marauder_initializers.txt",
                "marauder_1_1 = {\n\tname = \"y\"\n}\n");

        assertTrue(issues(Issue.Type.DUPLICATE_OF_VANILLA).isEmpty());
    }

    private List<Issue> issues(Issue.Type type) throws IOException {
        AuditReport report = new Auditor(game, mod).run();
        return report.issues().stream().filter(issue -> issue.type() == type)
                .collect(Collectors.toList());
    }

    private static void write(Path root, String relative, String text) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }
}
