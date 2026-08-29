package org.stellaris.portraitstudio.core.audit;

import org.stellaris.portraitstudio.core.PortraitData;
import org.stellaris.portraitstudio.core.PortraitScanner;
import org.stellaris.portraitstudio.core.PortraitSet;
import org.stellaris.portraitstudio.core.Progress;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;


/**
 * Сверяет мод с установленной игрой.
 * <p>
 * Проверки соответствуют правилам, которые движок нигде не сообщает: группы сливаются с ванильными,
 * портрет-модель не подменяется картинкой, ванильный default уходит в превью, а прескриптованные
 * империи зовут имена мимо слотов.
 */
public class Auditor {
    private final Path gameDir;
    private final Path modDir;
    /** Моды той же сборки: их покрытие считается общим. */
    private final List<Path> companions = new ArrayList<>();
    /** Моды-зависимости: их портреты видны по имени, но покрытие не наше. */
    private final List<Path> dependencies = new ArrayList<>();

    public Auditor(Path gameDir, Path modDir) {
        this.gameDir = gameDir;
        this.modDir = modDir;
    }

    public Auditor withCompanion(Path mod) {
        companions.add(mod);
        return this;
    }

    public Auditor withDependency(Path mod) {
        dependencies.add(mod);
        return this;
    }

    public AuditReport run() throws IOException {
        List<PortraitSet> sets = PortraitScanner.readPortraitSets(gameDir);
        sets.addAll(PortraitScanner.readPortraitSets(modDir));

        PortraitData mod = PortraitScanner.readPortraits(modDir);
        for (Path companion : companions) {
            mod.mergeFrom(PortraitScanner.readPortraits(companion));
            sets.addAll(PortraitScanner.readPortraitSets(companion));
        }

        PortraitData vanilla = PortraitScanner.readPortraits(gameDir);
        PortraitData known = new PortraitData();
        known.mergeFrom(vanilla);
        for (Path dependency : dependencies) {
            known.mergeFrom(PortraitScanner.readPortraits(dependency));
            sets.addAll(PortraitScanner.readPortraitSets(dependency));
        }

        // имена, которые зовут напрямую из скриптов: без них любая подмена выглядит бесхозной
        Map<String, String> scripted = new LinkedHashMap<>(PortraitScanner.readScriptedPortraits(gameDir));
        scripted.putAll(PortraitScanner.readScriptedPortraits(modDir));
        for (Path companion : companions) {
            scripted.putAll(PortraitScanner.readScriptedPortraits(companion));
        }

        AuditReport report = new AuditReport();
        Set<String> allSlots = new TreeSet<>();
        for (PortraitSet set : sets) {
            SetCoverage coverage = new SetCoverage(set.name(), set.speciesClass(), set.slots().size());
            for (String slot : set.slots()) {
                allSlots.add(slot);
                if (!mod.covers(slot)) {
                    coverage.missing().add(slot);
                }
            }
            report.coverage().add(coverage);
        }
        // по алфавиту: набор ищут по имени, а не по числу слотов в нём
        report.coverage().sort(Comparator.comparing(SetCoverage::set));

        report.portraitsPerSlot(perSlot(allSlots, mod), animatedSlots(allSlots, vanilla));
        report.vanillaLooks(vanilla.models.size(), vanilla.outfits.size());
        countLooksPerSet(report, vanilla);
        collectIssues(report, mod, vanilla, known, allSlots, scripted);
        return report;
    }

    /**
     * Сколько обликов даёт игроку один набор: лиц в наборе, помноженное на число нарядов, которыми
     * их переодевают. Считаем только по наборам из конструктора империи — мародёров и анклавы
     * игрок не выбирает, а их бедность утянула бы медиану вниз.
     */
    private void countLooksPerSet(AuditReport report, PortraitData vanilla) throws IOException {
        Set<String> playable = PortraitScanner.readPlayableSets(gameDir);
        Map<String, Integer> outfitCounts = PortraitScanner.readOutfitCounts(gameDir);
        List<AuditReport.SetLooks> looks = new ArrayList<>();

        for (PortraitSet set : PortraitScanner.readPortraitSets(gameDir)) {
            if (!playable.contains(set.name()) || set.slots().isEmpty()) {
                continue;
            }
            List<Integer> perSlot = new ArrayList<>();
            for (String slot : set.slots()) {
                perSlot.add(outfitsOf(slot, vanilla, outfitCounts));
            }
            perSlot.sort(Integer::compare);
            looks.add(new AuditReport.SetLooks(set.name(), set.slots().size(),
                    perSlot.get(perSlot.size() / 2)));
        }
        if (looks.isEmpty()) {
            return;
        }
        looks.sort(Comparator.comparingInt(AuditReport.SetLooks::looks));
        report.looksPerSet(looks.size(), looks.get(looks.size() / 2), looks.get(looks.size() - 1));
    }

    /** Число нарядов слота: у слота-группы берём одежду портретов, которые он показывает. */
    private static int outfitsOf(String slot, PortraitData vanilla, Map<String, Integer> counts) {
        String selector = vanilla.clothesOf.get(slot);
        if (selector == null) {
            for (String portrait : vanilla.portraitsOf(slot)) {
                selector = vanilla.clothesOf.get(portrait);
                if (selector != null) {
                    break;
                }
            }
        }
        return selector == null ? 1 : Math.max(1, counts.getOrDefault(selector, 1));
    }

    /** Медиана числа портретов в слотах, которые мод закрыл: пустые слоты смазали бы картину. */
    private static int perSlot(Set<String> slots, PortraitData mod) {
        List<Integer> counts = new ArrayList<>();
        for (String slot : slots) {
            if (!mod.covers(slot)) {
                continue;
            }
            counts.add(mod.groups.contains(slot) ? Math.max(1, mod.portraitsOf(slot).size()) : 1);
        }
        if (counts.isEmpty()) {
            return 0;
        }
        counts.sort(Integer::compare);
        return counts.get(counts.size() / 2);
    }

    /**
     * Сколько слотов в игре нарисованы моделью. У такого слота нет числа картинок: модель
     * анимирована, у неё мимика и несколько состояний, и сравнивать её с пачкой png нечем.
     */
    private static int animatedSlots(Set<String> slots, PortraitData vanilla) {
        int animated = 0;
        for (String slot : slots) {
            boolean model = vanilla.entities.contains(slot);
            for (String portrait : vanilla.portraitsOf(slot)) {
                model = model || vanilla.entities.contains(portrait);
            }
            if (model) {
                animated++;
            }
        }
        return animated;
    }

    private void collectIssues(AuditReport report, PortraitData mod, PortraitData vanilla,
                               PortraitData known, Set<String> allSlots, Map<String, String> scripted) {
        for (String broken : mod.brokenTextures) {
            int split = broken.indexOf(" -> ");
            report.issues().add(new Issue(Issue.Type.BROKEN_TEXTURE,
                    split < 0 ? broken : broken.substring(0, split),
                    split < 0 ? null : broken.substring(split + 4)));
        }

        // Дописать texturefile к ванильному портрету-модели недостаточно: движок рисует модель.
        for (Map.Entry<String, String> texture : mod.textures.entrySet()) {
            if (vanilla.entities.contains(texture.getKey()) && !mod.groups.contains(texture.getKey())) {
                report.issues().add(new Issue(Issue.Type.TEXTURE_OVER_ENTITY,
                        texture.getKey(), texture.getValue()));
            }
        }

        // Ванильный default остаётся в силе и уходит в превью на экране создания империи.
        for (String group : mod.groups) {
            String vanillaDefault = vanilla.groupDefaults.get(group);
            if (vanillaDefault != null && !mod.textures.containsKey(vanillaDefault)
                    && !mod.groups.contains(vanillaDefault)) {
                report.issues().add(new Issue(Issue.Type.VANILLA_PREVIEW, group, vanillaDefault));
            }
        }

        for (String group : mod.groupsUsingAdd) {
            report.issues().add(new Issue(Issue.Type.ADD_INSTEAD_OF_SET, group, null));
        }

        for (String reference : mod.referenced) {
            boolean exists = mod.declared.contains(reference) || mod.groups.contains(reference)
                    || known.declared.contains(reference) || known.groups.contains(reference)
                    || allSlots.contains(reference);
            if (!exists) {
                report.issues().add(new Issue(Issue.Type.DANGLING_REFERENCE, reference, null));
            }
        }

        // Группа вне слотов работает, если её имя — ванильный портрет или его зовёт скрипт.
        // Всё остальное игра не покажет: обычно это опечатка или остаток от переименования.
        for (String group : mod.groups) {
            if (allSlots.contains(group) || mod.referenced.contains(group)) {
                continue;
            }
            String script = scripted.get(group);
            if (vanilla.declared.contains(group) || vanilla.groups.contains(group)) {
                report.issues().add(new Issue(Issue.Type.GROUP_OVERRIDES_VANILLA, group, script));
            } else if (script != null) {
                report.issues().add(new Issue(Issue.Type.GROUP_CALLED_BY_SCRIPT, group, script));
            } else {
                report.issues().add(new Issue(Issue.Type.ORPHAN_GROUP, group, null));
            }
        }
    }

    /**
     * Ищет картинки, одинаковые по содержимому: у мода Anime Girls папки big и mid совпадали
     * файл в файл, из-за чего два слота показывали одно и то же. Считается отдельно — на большом
     * моде это чтение сотен мегабайт.
     */
    public List<Issue> findDuplicateImages() throws IOException {
        return findDuplicateImages(Progress.NONE);
    }

    /** @param progress получает счёт прочитанных картинок и может прервать чтение на любой из них */
    public List<Issue> findDuplicateImages(Progress progress) throws IOException {
        PortraitData mod = PortraitScanner.readPortraits(modDir);
        Map<String, String> byContent = new LinkedHashMap<>();
        List<Issue> duplicates = new ArrayList<>();
        int total = mod.textures.size();
        int done = 0;
        for (Map.Entry<String, String> texture : mod.textures.entrySet()) {
            if (progress.cancelled()) {
                break;
            }
            String hash = org.stellaris.portraitstudio.core.img.Images.contentHash(modDir.resolve(texture.getValue()));
            progress.step(++done, total);
            if (hash == null) {
                continue;
            }
            String first = byContent.putIfAbsent(hash, texture.getValue());
            if (first != null && !first.equals(texture.getValue())) {
                duplicates.add(new Issue(Issue.Type.DUPLICATE_IMAGE, texture.getValue(), first));
            }
        }
        return duplicates;
    }
}
