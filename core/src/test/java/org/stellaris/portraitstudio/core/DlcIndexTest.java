package org.stellaris.portraitstudio.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Откуда набор — из базовой игры или из дополнения. Прямой записи об этом в игре нет, и здесь
 * проверяется именно та косвенность, по которой ответ восстанавливается.
 */
class DlcIndexTest {
    @TempDir
    Path game;

    @Test
    void узнаётДополнениеПоПрямомуУсловиюНабора() throws IOException {
        sets("plantoids = {\n\tspecies_class = PLANT\n"
                + "\tconditional_portraits = {\n"
                + "\t\tplayable = { host_has_dlc = \"Plantoids Species Pack\" }\n"
                + "\t\tportraits = { \"plant_01\" }\n\t}\n}\n");

        assertEquals("Plantoids Species Pack", DlcIndex.ofSets(game).get("plantoids"));
    }

    /** Условие обычно спрятано за скриптовым триггером — имя дополнения знает только он. */
    @Test
    void разворачиваетСкриптовыйТриггер() throws IOException {
        triggers("has_lithoids = {\n\toptimize_memory\n\thost_has_dlc = \"Lithoids Species Pack\"\n}\n");
        sets("lithoids = {\n\tspecies_class = LITHOID\n"
                + "\tconditional_portraits = {\n\t\tplayable = { has_lithoids = yes }\n"
                + "\t\tportraits = { \"lith_01\" }\n\t}\n}\n");

        assertEquals("Lithoids Species Pack", DlcIndex.ofSets(game).get("lithoids"));
    }

    /**
     * Набор с безусловными портретами доступен всем, даже если внутри него есть лица из дополнения:
     * так устроены reptilians с портретами из Leviathans. Считать его DLC-шным — значит соврать
     * про весь набор из-за одного портрета.
     */
    @Test
    void наборСоСвободнымиПортретамиОстаётсяБазовым() throws IOException {
        sets("reptilians = {\n\tspecies_class = REP\n"
                + "\tportraits = { \"rep_01\" \"rep_02\" }\n"
                + "\tconditional_portraits = {\n"
                + "\t\tplayable = { host_has_dlc = \"Leviathans Story Pack\" }\n"
                + "\t\tportraits = { \"rep_leviathan\" }\n\t}\n}\n");

        assertFalse(DlcIndex.ofSets(game).containsKey("reptilians"));
    }

    /** Своих условий у набора может не быть — тогда отвечает его класс вида. */
    @Test
    void беретДополнениеУКлассаВидаЕслиУНабораУсловийНет() throws IOException {
        triggers("has_toxoids = {\n\thost_has_dlc = \"Toxoids Species Pack\"\n}\n");
        classes("TOX = {\n\tplayable = { has_toxoids = yes }\n}\n");
        sets("toxoids = {\n\tspecies_class = TOX\n"
                + "\tconditional_portraits = {\n\t\tportraits = { \"tox_01\" }\n\t}\n}\n");

        assertEquals("Toxoids Species Pack", DlcIndex.ofSets(game).get("toxoids"));
    }

    /** {@code has_not_machine_age_dlc} проверяет ОТСУТСТВИЕ дополнения — по нему судить нельзя. */
    @Test
    void неПутаетТриггерОтрицания() throws IOException {
        triggers("has_not_machine_age_dlc = {\n\tNOT = { host_has_dlc = \"The Machine Age\" }\n}\n");
        sets("odd = {\n\tspecies_class = MAM\n"
                + "\tconditional_portraits = {\n\t\tplayable = { has_not_machine_age_dlc = yes }\n"
                + "\t\tportraits = { \"odd_01\" }\n\t}\n}\n");

        assertFalse(DlcIndex.ofSets(game).containsKey("odd"));
    }

    @Test
    void безФайловИгрыОтвечаетПустойКартой() throws IOException {
        Map<String, String> dlc = DlcIndex.ofSets(game);

        assertEquals(0, dlc.size());
    }

    private void sets(String text) throws IOException {
        write(PortraitScanner.PORTRAIT_SETS_DIR + "/00_portrait_sets.txt", text);
    }

    private void triggers(String text) throws IOException {
        write("common/scripted_triggers/00_triggers.txt", text);
    }

    private void classes(String text) throws IOException {
        write("common/species_classes/00_species_classes.txt", text);
    }

    private void write(String relative, String text) throws IOException {
        Path file = game.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }
}
