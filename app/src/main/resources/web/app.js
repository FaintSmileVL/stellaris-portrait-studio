'use strict';

const TOKEN = new URLSearchParams(location.search).get('token') || '';

const I18N = {
    en: {
        'tab.setup': 'Setup', 'tab.coverage': 'Coverage', 'tab.issues': 'Issues', 'tab.import': 'Import',
        'setup.game': 'Game', 'setup.mod': 'Mod', 'setup.manual': 'Pick a folder manually',
        'setup.workshop': 'Also show Workshop mods (Steam overwrites them on update)',
        'setup.noMods': 'No mods with portraits in ',
        'setup.companions': 'Loaded together with it',
        'setup.companionsHint': 'Patches and add-ons that ship alongside your mod. Their portraits'
            + ' close slots too, so coverage counts them.',
        'setup.pickModFirst': 'Pick a mod first.',
        'sel.also': 'with ',
        'col.set': 'Set', 'col.class': 'Class', 'col.covered': 'Covered', 'col.missing': 'Uncovered slots',
        'action.refresh': 'Refresh', 'action.duplicates': 'Scan for duplicate images',
        'action.fixOverrides': 'Check vanilla overrides', 'action.preview': 'Preview',
        'action.fixThis': 'Fix this', 'tip.fixThis': 'Build the change that repairs it, to look at before writing',
        'action.fixPicked': 'Fix picked', 'action.pickAll': 'Pick all', 'action.pickNone': 'Pick none',
        'dup.keeps': 'stays', 'dup.removes': 'goes',
        'fix.nothing': 'Vanilla overrides are all in place — nothing to change.',
        'action.apply': 'Apply', 'action.fill': 'Distribute', 'action.browse': 'Browse…',
        'action.backups': 'Undo a change', 'action.restore': 'Restore',
        'picker.title': 'Pick a folder', 'picker.choose': 'Use this folder',
        'picker.images': 'Images here', 'picker.roots': 'Drives',
        'backup.title': 'Undo a change',
        'backup.none': 'Nothing has been applied to this mod yet.',
        'backup.files': 'files',
        'backup.confirm': 'Undo this change? Files created by the tool are removed, the previous'
            + ' versions come back.',
        'backup.done': 'Restored: ',
        'backup.removed': ', removed: ',
        'import.found': 'Images in this folder: ',
        'import.shownPart': ', showing the first ',
        'import.empty': 'No readable images here. Supported: png, jpg, bmp, gif.',
        'import.picked': 'Picked: ',
        'import.pickedAll': 'Nothing picked — the whole folder goes in. Click to pick, ctrl to add,'
            + ' shift for a range, or drag a box over them.',
        'action.clearPicked': 'Take the whole folder',
        'tip.clearPicked': 'Drop the selection and import every image in the folder',
        'tip.pagePrev': 'Previous page of the folder', 'tip.pageNext': 'Next page of the folder',
        'tip.tab.setup': 'Pick the game, the mod, and the mods loaded alongside it',
        'tip.tab.coverage': 'Which slot of every portrait set your mod covers',
        'tip.tab.issues': 'What the game will silently ignore in your mod',
        'tip.tab.import': 'Turn a folder of pictures into a portrait set',
        'tip.lang': 'Interface language',
        'tip.refresh': 'Read the game and the mod again and recount',
        'tip.backups': 'Every applied change, and a way back from each',
        'tip.duplicates': 'Hash every picture in the mod to find copies under different names.'
            + ' Minutes on a big mod, can be stopped',
        'tip.cancel': 'Stop reading pictures',
        'tip.fixOverrides': 'Look for vanilla portraits defined by a 3D model that a texturefile'
            + ' cannot replace, and build the overrides for them',
        'tip.preview': 'Show what would change without writing anything',
        'tip.apply': 'Write the changes. Previous versions go to .sps-backup',
        'tip.fill': 'Spread the mod folders over every slot of this set',
        'tip.fillSelected': 'Spread the mod folders over the ticked slots only',
        'tip.restore': 'Put the mod back to how it was before this change',
        'tip.openSlots': 'Show the slots of this set with their portraits',
        'tip.browse': 'Pick the folder by clicking through the drives',
        'tip.choose': 'Use the folder shown above',
        'tip.close': 'Close',
        'tip.workshop': 'Workshop copies are overwritten by Steam on update, so they are not worth editing',
        'tip.importFrom': 'Folder with the pictures to import',
        'tip.importName': 'Name of the set: becomes the folder and the prefix of every portrait name',
        'tip.importSlot': 'Vanilla slot this set takes over, for example mam9',
        'tip.colCovered': 'Slots of the set that your mod replaces',
        'tip.colMissing': 'Slots left showing vanilla portraits',
        'import.hint': 'Turn a folder of images into a portrait set that takes over a vanilla slot.',
        'import.folder': 'Folder with images', 'import.name': 'Set name', 'import.slot': 'Vanilla slot to take over',
        'sel.none': 'Nothing selected', 'sel.game': 'Game', 'sel.mod': 'Mod',
        'slots.covered': 'covered by your mod', 'slot.empty': 'This slot shows vanilla portraits.',
        'action.fillSelected': 'Distribute into selected',
        'slot.picked': 'Selected: ', 'slot.pickHint': 'Tick the slots to spread your folders over.',
        'slot.free': 'vanilla', 'slot.taken': 'yours',
        'plan.nothing': 'Nothing to change.', 'plan.applied': 'Applied. Files written: ',
        'plan.written': 'written', 'plan.deleted': 'removed', 'plan.everyFile': 'Every file, one by one',
        'action.renumber': 'Close gaps in numbering',
        'tip.renumber': 'Renaming what follows a removed picture keeps the numbering unbroken, but'
            + ' makes the change many times larger',
        'plan.backup': 'Backup: ', 'issues.none': 'No problems found.',
        'dup.scanning': 'Reading images…', 'action.cancel': 'Cancel',
        'type.BROKEN_TEXTURE': 'Missing image files',
        'desc.BROKEN_TEXTURE': 'A texturefile points at a file that is not there. The portrait will not render.',
        'type.TEXTURE_OVER_ENTITY': 'Texture over a 3D portrait',
        'desc.TEXTURE_OVER_ENTITY': 'These vanilla portraits are defined by an entity (a 3D model). Adding a texturefile does not replace them — the model wins. Only a portrait_group under the same name overrides it.',
        'type.VANILLA_PREVIEW': 'Vanilla preview',
        'desc.VANILLA_PREVIEW': 'The vanilla default of this group still points at a vanilla portrait, so the empire creation screen shows vanilla even though clicking picks yours.',
        'type.ADD_INSTEAD_OF_SET': 'add instead of set',
        'desc.ADD_INSTEAD_OF_SET': 'Portrait groups merge instead of replacing. With add the vanilla portraits stay in the list; set clears them first.',
        'type.DANGLING_REFERENCE': 'References to nothing',
        'desc.DANGLING_REFERENCE': 'A group lists a portrait that exists neither in your mod nor in the game.',
        'type.GROUP_OVERRIDES_VANILLA': 'Groups that take over a vanilla portrait',
        'desc.GROUP_OVERRIDES_VANILLA': 'The name matches a vanilla portrait, so the group replaces it. This is how a portrait defined by a 3D model gets replaced at all — nothing to fix here.',
        'type.GROUP_CALLED_BY_SCRIPT': 'Groups a script asks for by name',
        'desc.GROUP_CALLED_BY_SCRIPT': 'Not a slot, but a script says portrait = name — prescripted empires, marauders, events. The file that asks for it is shown next to the name.',
        'type.ORPHAN_GROUP': 'Groups nothing asks for',
        'desc.ORPHAN_GROUP': 'The name is not a slot, not a vanilla portrait, and no script mentions it. Usually a typo or a leftover after renaming: the game will never show this group.',
        'issues.show': 'Show the list',
        'severity.error': 'breaks', 'severity.warn': 'works, but not as meant', 'severity.info': 'as intended',
        'type.DUPLICATE_IMAGE': 'Duplicate images',
        'desc.DUPLICATE_IMAGE': 'Different portrait names point at byte-identical pictures, so two slots show the same face. Fixing removes the copy found later, cleans its name out of the rules, and closes the gap left in the numbering.'
    },
    ru: {
        'tab.setup': 'Настройка', 'tab.coverage': 'Покрытие', 'tab.issues': 'Проблемы', 'tab.import': 'Импорт',
        'setup.game': 'Игра', 'setup.mod': 'Мод', 'setup.manual': 'Выбрать папку вручную',
        'setup.workshop': 'Показывать и моды мастерской (Steam перезапишет их при обновлении)',
        'setup.noMods': 'Модов с портретами нет в папке ',
        'setup.companions': 'Грузится вместе с ним',
        'setup.companionsHint': 'Патчи и дополнения, которые стоят рядом с вашим модом. Их портреты'
            + ' тоже закрывают слоты, поэтому покрытие считается вместе с ними.',
        'setup.pickModFirst': 'Сначала выберите мод.',
        'sel.also': 'вместе с ',
        'col.set': 'Набор', 'col.class': 'Класс', 'col.covered': 'Закрыто', 'col.missing': 'Незакрытые слоты',
        'action.refresh': 'Обновить', 'action.duplicates': 'Искать дубликаты картинок',
        'action.fixOverrides': 'Проверить ванильные подмены', 'action.preview': 'Предпросмотр',
        'action.fixThis': 'Исправить', 'tip.fixThis': 'Собрать правку, которая это чинит, — сначала покажем, что изменится',
        'action.fixPicked': 'Исправить выбранные', 'action.pickAll': 'Выбрать все', 'action.pickNone': 'Снять все',
        'dup.keeps': 'остаётся', 'dup.removes': 'удалим',
        'fix.nothing': 'Ванильные подмены на месте — менять нечего.',
        'action.apply': 'Применить', 'action.fill': 'Раздать', 'action.browse': 'Обзор…',
        'action.backups': 'Откатить правку', 'action.restore': 'Вернуть',
        'picker.title': 'Выбор папки', 'picker.choose': 'Выбрать эту папку',
        'picker.images': 'Картинок здесь', 'picker.roots': 'Диски',
        'backup.title': 'Откат правки',
        'backup.none': 'К этому моду ещё ничего не применяли.',
        'backup.files': 'файлов',
        'backup.confirm': 'Откатить эту правку? Созданные утилитой файлы будут удалены, прежние'
            + ' версии вернутся на место.',
        'backup.done': 'Возвращено файлов: ',
        'backup.removed': ', удалено созданных: ',
        'import.found': 'Картинок в папке: ',
        'import.shownPart': ', показаны первые ',
        'import.empty': 'Читаемых картинок здесь нет. Понимаются png, jpg, bmp, gif.',
        'import.picked': 'Выбрано: ',
        'import.pickedAll': 'Ничего не выбрано — пойдёт вся папка. Клик выбирает, ctrl добавляет,'
            + ' shift берёт подряд, можно обвести рамкой.',
        'action.clearPicked': 'Взять всю папку',
        'tip.clearPicked': 'Снять выделение и импортировать все картинки папки',
        'tip.pagePrev': 'Предыдущая страница папки', 'tip.pageNext': 'Следующая страница папки',
        'tip.tab.setup': 'Выбор игры, мода и модов, которые грузятся вместе с ним',
        'tip.tab.coverage': 'Какие слоты наборов портретов закрыты вашим модом',
        'tip.tab.issues': 'То, что игра молча пропустит в вашем моде',
        'tip.tab.import': 'Превратить папку с картинками в набор портретов',
        'tip.lang': 'Язык интерфейса',
        'tip.refresh': 'Перечитать игру и мод, пересчитать покрытие',
        'tip.backups': 'Все применённые правки и возврат к состоянию до любой из них',
        'tip.duplicates': 'Прочитать все картинки мода и найти копии под разными именами.'
            + ' На большом моде это минуты, можно прервать',
        'tip.cancel': 'Прервать чтение картинок',
        'tip.fixOverrides': 'Поискать ванильные портреты-модели, которые texturefile не заменит,'
            + ' и собрать для них подмену',
        'tip.preview': 'Показать, что изменится, ничего не записывая',
        'tip.apply': 'Записать изменения. Прежние версии уйдут в .sps-backup',
        'tip.fill': 'Разложить папки мода по всем слотам этого набора',
        'tip.fillSelected': 'Разложить папки мода только по отмеченным слотам',
        'tip.restore': 'Вернуть мод к состоянию до этой правки',
        'tip.openSlots': 'Показать слоты набора с портретами',
        'tip.browse': 'Выбрать папку, пройдя по дискам',
        'tip.choose': 'Взять папку, показанную выше',
        'tip.close': 'Закрыть',
        'tip.workshop': 'Копии из мастерской Steam перезаписывает при обновлении, править их бессмысленно',
        'tip.importFrom': 'Папка с картинками, которые нужно импортировать',
        'tip.importName': 'Имя набора: станет и папкой, и началом имён всех портретов',
        'tip.importSlot': 'Ванильный слот, который набор перехватит, например mam9',
        'tip.colCovered': 'Слоты набора, которые заменяет ваш мод',
        'tip.colMissing': 'Слоты, где остаются ванильные портреты',
        'import.hint': 'Превратить папку с картинками в набор портретов, который перехватывает ванильный слот.',
        'import.folder': 'Папка с картинками', 'import.name': 'Имя набора', 'import.slot': 'Ванильный слот',
        'sel.none': 'Ничего не выбрано', 'sel.game': 'Игра', 'sel.mod': 'Мод',
        'slots.covered': 'закрыто модом', 'slot.empty': 'Этот слот показывает ванильные портреты.',
        'action.fillSelected': 'Раздать на выбранные',
        'slot.picked': 'Выбрано: ', 'slot.pickHint': 'Отметьте слоты, по которым раздать папки.',
        'slot.free': 'ваниль', 'slot.taken': 'ваш',
        'plan.nothing': 'Менять нечего.', 'plan.applied': 'Готово. Файлов записано: ',
        'plan.written': 'записать', 'plan.deleted': 'удалить', 'plan.everyFile': 'Все файлы по одному',
        'action.renumber': 'Подтянуть нумерацию',
        'tip.renumber': 'Переименовать то, что идёт после удалённой картинки, чтобы номера шли'
            + ' подряд. Правка от этого разрастается в разы',
        'plan.backup': 'Бэкап: ', 'issues.none': 'Проблем не найдено.',
        'dup.scanning': 'Читаю картинки…', 'action.cancel': 'Отмена',
        'type.BROKEN_TEXTURE': 'Ссылки на отсутствующие картинки',
        'desc.BROKEN_TEXTURE': 'texturefile указывает на файл, которого нет. Портрет не отрисуется.',
        'type.TEXTURE_OVER_ENTITY': 'Текстура поверх 3D-портрета',
        'desc.TEXTURE_OVER_ENTITY': 'Эти ванильные портреты заданы моделью (entity). Дописанный texturefile их не заменит — побеждает модель. Перебивает только portrait_group с тем же именем.',
        'type.VANILLA_PREVIEW': 'Ванильное превью',
        'desc.VANILLA_PREVIEW': 'Ванильный default группы всё ещё ведёт на ванильный портрет: в окне создания империи видна ваниль, хотя по клику выбирается ваш портрет.',
        'type.ADD_INSTEAD_OF_SET': 'add вместо set',
        'desc.ADD_INSTEAD_OF_SET': 'Группы портретов сливаются, а не заменяются. С add ванильные портреты остаются в списке; set сначала очищает его.',
        'type.DANGLING_REFERENCE': 'Ссылки в никуда',
        'desc.DANGLING_REFERENCE': 'Группа перечисляет портрет, которого нет ни в моде, ни в игре.',
        'type.GROUP_OVERRIDES_VANILLA': 'Группы, подменяющие ванильный портрет',
        'desc.GROUP_OVERRIDES_VANILLA': 'Имя совпадает с ванильным портретом, поэтому группа его перехватывает. Только так и можно заменить портрет, заданный 3D-моделью, — чинить нечего.',
        'type.GROUP_CALLED_BY_SCRIPT': 'Группы, которые зовут по имени из скрипта',
        'desc.GROUP_CALLED_BY_SCRIPT': 'Это не слот, но в скрипте написано portrait = имя — так устроены прескриптованные империи, мародёры и события. Рядом с именем указан файл, который его зовёт.',
        'type.ORPHAN_GROUP': 'Группы, которые никто не зовёт',
        'desc.ORPHAN_GROUP': 'Имя не слот, не ванильный портрет, и ни один скрипт его не упоминает. Обычно это опечатка или остаток после переименования: игра такую группу не покажет.',
        'issues.show': 'Показать список',
        'severity.error': 'не работает', 'severity.warn': 'работает не так', 'severity.info': 'так и задумано',
        'type.DUPLICATE_IMAGE': 'Одинаковые картинки',
        'desc.DUPLICATE_IMAGE': 'Разные имена портретов ведут на побайтово одинаковые картинки, поэтому два слота показывают одно лицо. Исправление удалит ту копию, что нашлась позже, вычистит её имя из правил и подтянет нумерацию, чтобы не осталось дырки.'
    }
};

/** Язык, на котором говорит браузер: до ответа сервера это лучшая догадка о языке пользователя. */
function browserLanguage() {
    const wanted = (navigator.languages || [navigator.language || '']).map(code => code.slice(0, 2));
    return wanted.find(code => I18N[code]) || 'en';
}

const state = {
    lang: localStorage.getItem('sps-lang') || browserLanguage(),
    showWorkshop: localStorage.getItem('sps-workshop') === '1',
    companions: JSON.parse(localStorage.getItem('sps-companions') || '[]'),
    found: null,
    openSet: null,
    pickedSlots: [],
    picked: [],
    lastPicked: -1,
    importOffset: 0,
    importTotal: 0,
    pickedDupes: [],
    shownIssues: [],
    renumber: localStorage.getItem('sps-renumber') !== '',
    game: null,
    mod: null,
    audit: null,
    planId: null
};

const t = key => (I18N[state.lang][key] || I18N.en[key] || key);
const $ = sel => document.querySelector(sel);

/** quiet — ошибку разбирает вызывающий: например, запомненная папка просто исчезла с диска. */
async function api(path, params, quiet) {
    const query = new URLSearchParams(params || {});
    const response = await fetch('/api/' + path + (query.toString() ? '?' + query : ''),
        {headers: {'X-SPS-Token': TOKEN}});
    const data = await response.json();
    if (data.error) {
        if (!quiet) {
            toast(data.error);
        }
        throw new Error(data.error);
    }
    return data;
}

function toast(message) {
    const el = $('#toast');
    el.textContent = message;
    el.classList.add('show');
    setTimeout(() => el.classList.remove('show'), 2600);
}

function applyLanguage() {
    document.querySelectorAll('[data-i18n]').forEach(el => el.textContent = t(el.dataset.i18n));
    document.querySelectorAll('[data-tip]').forEach(el => el.title = t(el.dataset.tip));
    renderSelection();
    if (state.found) {
        renderMods();
        renderCompanions();
    }
    if (state.audit) {
        renderCoverage();
        renderIssues(state.audit.issues);
    }
}

function renderSelection() {
    const box = $('#selection');
    if (!state.game || !state.mod) {
        box.textContent = t('sel.none');
        return;
    }
    const also = state.companions.length
        ? ` · ${t('sel.also')}<b>${state.companions.map(nameOfMod).join(', ')}</b>` : '';
    box.innerHTML = `${t('sel.game')}: <b>${state.game.version || ''}</b>`
        + ` · ${t('sel.mod')}: <b>${state.mod.name}</b>${also}`;
}

function nameOfMod(path) {
    const known = state.found
        ? state.found.mods.concat(state.found.workshopMods).find(mod => mod.path === path) : null;
    return known ? known.name : path;
}

/* ---------- Setup ---------- */

async function loadSetup() {
    state.found = await api('locate');
    $('#app-version').textContent = state.found.appVersion;
    // язык системы важнее языка браузера, но выбор пользователя важнее обоих
    if (!localStorage.getItem('sps-lang') && I18N[state.found.systemLang]
            && state.found.systemLang !== state.lang) {
        state.lang = state.found.systemLang;
        $('#lang').value = state.lang;
        applyLanguage();
    }
    const games = $('#games');
    games.innerHTML = '';
    state.found.games.forEach(game =>
        games.append(card(game.path, game.version || '', () => selectGame(game))));
    if (state.found.games.length === 1) {
        selectGame(state.found.games[0], true);
    }
    renderMods();
    renderCompanions();
    browse('');
}

/**
 * По умолчанию показываем только моды из локальной папки Paradox: мастерская — это скачанные копии,
 * которые Steam перезапишет, править их бессмысленно.
 */
function renderMods() {
    const box = $('#mods');
    box.innerHTML = '';
    const list = state.found.mods.concat(state.showWorkshop ? state.found.workshopMods : []);
    if (!list.length) {
        box.innerHTML = `<p class="hint">${t('setup.noMods')}${state.found.localModsDir}</p>`;
        return;
    }
    list.forEach(mod => {
        const meta = [mod.supported || '?', mod.workshop ? 'workshop' : 'local'].join(' · ');
        const el = card(mod.name, meta + '\n' + mod.path, () => selectMod(mod));
        if (state.mod && state.mod.path === mod.path) {
            el.classList.add('selected');
        }
        box.append(el);
    });
}

/** Соседи — те же найденные моды, кроме выбранного: галочка добавляет их покрытие к нашему. */
function renderCompanions() {
    const box = $('#companions');
    box.innerHTML = '';
    if (!state.mod) {
        box.innerHTML = `<p class="hint">${t('setup.pickModFirst')}</p>`;
        return;
    }
    const list = state.found.mods.concat(state.showWorkshop ? state.found.workshopMods : [])
        .filter(mod => mod.path !== state.mod.path);
    list.forEach(mod => {
        const label = document.createElement('label');
        label.className = 'inline';
        label.title = mod.path;                          // какой именно мод отмечаем — видно по пути
        const check = document.createElement('input');
        check.type = 'checkbox';
        check.checked = state.companions.includes(mod.path);
        check.onchange = () => toggleCompanion(mod.path, check.checked);
        const text = document.createElement('span');
        text.textContent = mod.name;
        const meta = document.createElement('span');
        meta.className = 'meta';
        meta.textContent = mod.workshop ? 'workshop' : 'local';
        label.append(check, text, meta);
        box.append(label);
    });
}

function toggleCompanion(path, enabled) {
    state.companions = state.companions.filter(known => known !== path);
    if (enabled) {
        state.companions.push(path);
    }
    localStorage.setItem('sps-companions', JSON.stringify(state.companions));
    renderSelection();
    trySelect();
}

function card(title, meta, onClick) {
    const el = document.createElement('div');
    el.className = 'card';
    el.innerHTML = `<div class="name"></div><div class="meta"></div>`;
    el.querySelector('.name').textContent = title;
    el.querySelector('.meta').textContent = meta;
    el.onclick = () => {
        el.parentElement.querySelectorAll('.card').forEach(c => c.classList.remove('selected'));
        el.classList.add('selected');
        onClick();
    };
    return el;
}

function selectGame(game, silent) {
    state.game = game;
    renderSelection();
    if (!silent) {
        toast(game.path);
    }
    trySelect();
}

function selectMod(mod) {
    state.mod = mod;
    state.companions = state.companions.filter(path => path !== mod.path);
    renderSelection();
    renderCompanions();
    trySelect();
}

/**
 * Пересчитывает выбранное, но никуда не уводит: выбор игры, мода и соседей идёт подряд, и прыжок
 * на покрытие после каждого клика заставлял возвращаться назад.
 */
async function trySelect() {
    if (!state.game || !state.mod) {
        return;
    }
    const selection = await api('select', {
        game: state.game.path,
        mod: state.mod.path,
        also: state.companions.join('|')
    });
    if (selection.also.join('|') !== state.companions.join('|')) {
        state.companions = selection.also;               // папки могли исчезнуть с прошлого запуска
        localStorage.setItem('sps-companions', JSON.stringify(state.companions));
        renderSelection();
        renderCompanions();
    }
    await refreshAudit();
    await loadSlotList();
}

async function browse(path) {
    const listing = await api('browse', {path: path || ''});
    const box = $('#browser');
    box.innerHTML = `<div class="path">${listing.path || '/'}</div><ul></ul>`;
    const list = box.querySelector('ul');
    if (listing.parent !== null && listing.path) {
        list.append(entry('..', () => browse(listing.parent)));
    }
    listing.dirs.forEach(dir => {
        const item = entry(dir.name, () => browse(dir.path));
        if (dir.isMod) {
            item.classList.add('is-mod');
            item.onclick = () => selectMod({name: dir.name, path: dir.path});
        }
        list.append(item);
    });
}

function entry(text, onClick) {
    const li = document.createElement('li');
    li.textContent = text;
    li.onclick = onClick;
    return li;
}

/* ---------- Выбор папки ---------- */

const picker = {path: '', onPick: null};

/** Тот же обход дисков, что и на вкладке настройки, но панелью и с ответом наружу. */
async function openPicker(startPath, onPick) {
    picker.onPick = onPick;
    $('#picker-panel').classList.remove('hidden');
    try {
        await pickerBrowse(startPath, true);
    } catch (error) {
        await pickerBrowse('');                          // папки уже нет — начнём с дисков
    }
}

async function pickerBrowse(path, quiet) {
    const listing = await api('browse', {path: path || ''}, quiet);
    picker.path = listing.path;
    $('#picker-path').textContent = listing.path || t('picker.roots');
    $('#picker-count').textContent = listing.path ? `${t('picker.images')}: ${listing.images}` : '';
    $('#picker-choose').disabled = !listing.path;

    const list = $('#picker-list');
    list.innerHTML = '';
    if (listing.path) {
        list.append(entry('..', () => pickerBrowse(listing.parent)));
    }
    listing.dirs.forEach(dir => list.append(entry(dir.name, () => pickerBrowse(dir.path))));
}

/** Имя набора по имени папки: в именах портретов игра понимает только латиницу и подчёркивание. */
function suggestSetName(path) {
    const folder = path.split(/[\\/]/).filter(Boolean).pop() || '';
    return folder.toLowerCase().replace(/[^a-z0-9]+/g, '_').replace(/^_+|_+$/g, '');
}

/* ---------- Coverage ---------- */

async function refreshAudit() {
    state.audit = await api('audit');
    renderCoverage();
    renderIssues(state.audit.issues);
}

function renderCoverage() {
    const report = state.audit;
    $('#coverage-total').textContent = `${report.covered} / ${report.total} ${t('slots.covered')}`;
    const body = $('#coverage-table tbody');
    body.innerHTML = '';
    report.coverage.forEach(set => {
        const share = set.total ? set.covered / set.total : 0;
        const row = document.createElement('tr');
        row.innerHTML = `
            <td>${set.set}</td>
            <td>${set.class}</td>
            <td><span class="bar ${share === 1 ? '' : share === 0 ? 'empty' : 'partial'}">
                <span style="width:${Math.round(share * 100)}%"></span></span> ${set.covered}/${set.total}</td>
            <td class="missing">${set.missing.join(' ')}</td>
            <td></td>`;
        const fill = document.createElement('button');
        fill.className = 'small';
        fill.textContent = t('action.fill');
        fill.title = t('tip.fill');
        fill.onclick = () => planFill(set.set);
        row.lastElementChild.append(fill);
        const name = row.querySelector('td');
        name.title = t('tip.openSlots');
        name.onclick = () => openSlots(set);
        body.append(row);
    });
}

async function openSlots(set) {
    const panel = $('#slot-panel');
    $('#slot-title').textContent = `${set.set} — ${set.class}`;
    const body = $('#slot-body');
    body.innerHTML = '';
    panel.classList.remove('hidden');
    state.openSet = set.set;
    state.pickedSlots = [];
    renderSlotSelection();

    const detail = await api('set', {name: set.set});
    detail.slots.forEach(slot => {
        const block = document.createElement('div');
        const title = document.createElement('h3');
        const check = document.createElement('input');
        check.type = 'checkbox';
        check.onchange = () => pickSlot(slot.name, check.checked);
        title.append(check, document.createTextNode(' ' + slot.name
            + (slot.covered ? ` — ${slot.count}` : ' — ' + t('slot.empty'))));
        block.append(title);
        const grid = document.createElement('div');
        grid.className = 'grid';
        slot.portraits.forEach(portrait => {
            const figure = document.createElement('figure');
            const img = document.createElement('img');
            img.loading = 'lazy';
            img.src = `/api/thumb?token=${TOKEN}&size=160&path=${encodeURIComponent(portrait.path)}`;
            const caption = document.createElement('figcaption');
            caption.textContent = portrait.name;
            figure.append(img, caption);
            grid.append(figure);
        });
        block.append(grid);
        body.append(block);
    });
}

function pickSlot(name, picked) {
    state.pickedSlots = state.pickedSlots.filter(slot => slot !== name);
    if (picked) {
        state.pickedSlots.push(name);
    }
    renderSlotSelection();
}

function renderSlotSelection() {
    $('#slot-selection').textContent = state.pickedSlots.length
        ? t('slot.picked') + state.pickedSlots.join(' ') : t('slot.pickHint');
    $('#fill-selected').disabled = !state.pickedSlots.length;
}

/* ---------- Issues ---------- */

/** Что утилита умеет собрать сама — кнопка появляется прямо у проблемы, а не отдельно в панели. */
const FIXES = {
    TEXTURE_OVER_ENTITY: () => planFix(),
    VANILLA_PREVIEW: () => planFix()
};

/** Цвет и порядок задаёт серьёзность: ошибка — не работает, предупреждение — работает не так. */
const SEVERITY = {ERROR: {order: 0, css: 'error'}, WARNING: {order: 1, css: 'warn'},
    INFO: {order: 2, css: 'info'}};
/** Длинный список прячем под раскрывающийся заголовок: имён бывает под сотню. */
const LIST_LIMIT = 8;

function renderIssues(issues) {
    const box = $('#issue-list');
    box.innerHTML = '';
    state.shownIssues = issues;
    if (!issues || !issues.length) {
        box.innerHTML = `<p class="hint">${t('issues.none')}</p>`;
        return;
    }
    const byType = {};
    issues.forEach(issue => (byType[issue.type] = byType[issue.type] || []).push(issue));
    const kindOf = type => SEVERITY[byType[type][0].severity] || SEVERITY.WARNING;
    Object.keys(byType).sort((a, b) => kindOf(a).order - kindOf(b).order).forEach(type => {
        const group = byType[type];
        const kind = kindOf(type);
        const expected = kind === SEVERITY.INFO;
        const block = document.createElement('div');
        block.className = 'issue ' + kind.css;
        block.innerHTML = `<h3><span class="badge">${t('severity.' + kind.css)}</span>`
            + `${t('type.' + type)} — ${group.length}</h3><p>${t('desc.' + type)}</p>`;
        const heading = block.querySelector('h3');
        if (type === 'DUPLICATE_IMAGE') {
            const all = group.map(issue => issue.subject);
            const toggle = document.createElement('button');
            toggle.className = 'small';
            const allPicked = all.every(path => state.pickedDupes.includes(path));
            toggle.textContent = t(allPicked ? 'action.pickNone' : 'action.pickAll');
            toggle.onclick = () => {
                state.pickedDupes = allPicked ? [] : all;
                renderIssues(state.shownIssues);
            };
            const renumber = document.createElement('label');
            renumber.className = 'inline';
            renumber.title = t('tip.renumber');
            const renumberBox = document.createElement('input');
            renumberBox.type = 'checkbox';
            renumberBox.checked = state.renumber;
            renumberBox.onchange = () => {
                state.renumber = renumberBox.checked;
                localStorage.setItem('sps-renumber', state.renumber ? '1' : '');
            };
            const renumberText = document.createElement('span');
            renumberText.textContent = t('action.renumber');
            renumber.append(renumberBox, renumberText);

            const fix = document.createElement('button');
            fix.className = 'small primary';
            fix.textContent = `${t('action.fixPicked')} (${state.pickedDupes.length})`;
            fix.title = t('tip.fixThis');
            fix.disabled = !state.pickedDupes.length;
            fix.onclick = () => planDuplicates(state.pickedDupes);
            heading.append(renumber, toggle, fix);
        } else if (FIXES[type]) {
            const fix = document.createElement('button');
            fix.className = 'small primary';
            fix.textContent = t('action.fixThis');
            fix.title = t('tip.fixThis');
            fix.onclick = () => FIXES[type]();
            heading.append(fix);
        }

        const lines = group.slice(0, 60)
            .map(issue => issue.subject + (issue.detail ? ' → ' + issue.detail : ''));
        const items = type === 'DUPLICATE_IMAGE'
            ? duplicateList(group.slice(0, 60)) : document.createElement('div');
        items.className = 'items';
        if (type !== 'DUPLICATE_IMAGE') {
            items.textContent = lines.join('\n');
        }
        if (expected || lines.length > LIST_LIMIT) {
            const folded = document.createElement('details');
            const summary = document.createElement('summary');
            summary.textContent = `${t('issues.show')} (${group.length})`;
            folded.append(summary, items);
            block.append(folded);
        } else {
            block.append(items);
        }
        box.append(block);
    });
}

/* ---------- Поиск дубликатов ---------- */

/**
 * Поиск идёт на сервере в своём потоке: здесь только опрос состояния, поэтому кнопка отмены
 * работает и на моде, который читается минутами.
 */
async function startDuplicateScan() {
    showScanProgress(await api('duplicates'));
    while (true) {
        await new Promise(resolve => setTimeout(resolve, 400));
        const status = await api('duplicates/status');
        if (status.cancelled && !status.finished) {
            continue;                                    // отмену увидит сервер на ближайшей картинке
        }
        if (!status.running) {
            showScanProgress(null);
            if (!status.cancelled) {
                // по умолчанию отмечены все найденные копии: обычно убирают их разом
                state.pickedDupes = status.issues.map(issue => issue.subject);
                renderIssues((state.audit ? state.audit.issues : []).concat(status.issues));
            }
            return;
        }
        showScanProgress(status);
    }
}

function showScanProgress(status) {
    const label = $('#scan-progress');
    const cancel = $('#scan-cancel');
    label.classList.toggle('hidden', !status);
    cancel.classList.toggle('hidden', !status);
    $('#scan-duplicates').disabled = Boolean(status);
    if (status) {
        label.textContent = status.total
            ? `${t('dup.scanning')} ${status.done}/${status.total}` : t('dup.scanning');
    }
}

/**
 * Одинаковость картинок словами не объяснить: показываем обе рядом, крупную — по наведению.
 * Слева та, что останется, справа та, которую уберём; галочка решает, трогать ли эту пару вообще.
 */
function duplicateList(issues) {
    const list = document.createElement('div');
    issues.forEach(issue => {
        const row = document.createElement('div');
        row.className = 'dup';
        const check = document.createElement('input');
        check.type = 'checkbox';
        check.checked = state.pickedDupes.includes(issue.subject);
        check.onchange = () => pickDupe(issue.subject, check.checked);
        row.append(check,
            duplicateSide(issue.otherPath, issue.detail, t('dup.keeps')),
            duplicateSide(issue.path, issue.subject, t('dup.removes'), 'goes'));
        list.append(row);
    });
    return list;
}

function duplicateSide(path, name, label, css) {
    const side = document.createElement('figure');
    side.className = 'side ' + (css || '');
    side.title = name;
    const caption = document.createElement('figcaption');
    caption.textContent = `${label}: ${name.split('/').pop()}`;
    side.append(smallThumb(path), caption);
    return side;
}

function pickDupe(path, picked) {
    state.pickedDupes = state.pickedDupes.filter(known => known !== path);
    if (picked) {
        state.pickedDupes.push(path);
    }
    renderIssues(state.shownIssues);
}

function smallThumb(path) {
    const img = document.createElement('img');
    img.loading = 'lazy';
    img.src = `/api/thumb?token=${TOKEN}&size=64&path=${encodeURIComponent(path)}`;
    img.onmouseenter = () => showZoom(img, path);
    img.onmouseleave = hideZoom;
    return img;
}

function showZoom(anchor, path) {
    const zoom = $('#zoom');
    zoom.innerHTML = '';
    const big = document.createElement('img');
    big.src = `/api/thumb?token=${TOKEN}&size=360&path=${encodeURIComponent(path)}`;
    zoom.append(big);
    const box = anchor.getBoundingClientRect();
    // окошко держим у картинки, но не даём ему уехать за нижний край экрана
    zoom.style.left = Math.min(box.right + 12, window.innerWidth - 380) + 'px';
    zoom.style.top = Math.min(box.top, window.innerHeight - 400) + 'px';
    zoom.classList.remove('hidden');
}

function hideZoom() {
    $('#zoom').classList.add('hidden');
}

/* ---------- Plans ---------- */

async function planFill(set, slots) {
    showPlan(await api('plan/fill', {set: set, slots: (slots || []).join(',')}));
}

/** Убрать копии: удаляется та, что нашлась позже, — первая остаётся, ссылки на неё не трогаем. */
async function planDuplicates(only) {
    showPlan(await api('plan/duplicates',
        {only: (only || []).join('|'), renumber: state.renumber ? '1' : '0'}));
}

/** Пустой план не показываем панелью: раньше кнопка «чинила» и внешне не происходило ничего. */
async function planFix() {
    const plan = await api('plan/fix');
    if (!plan.changes.length) {
        toast(t('fix.nothing'));
        return;
    }
    showPlan(plan);
}

async function planImport() {
    showPlan(await api('plan/import', {
        from: $('#import-from').value.trim(),
        name: $('#import-name').value.trim(),
        slot: $('#import-slot').value.trim(),
        files: state.picked.join('|')                    // пусто — берём всю папку
    }));
}

/** Сколько картинок показываем за раз: папка портретов бывает и на несколько сотен файлов. */
const PAGE_SIZE = 40;

/** Что именно уедет в мод: до применения это единственный способ увидеть картинки. */
async function showImportPreview(path, keepPicked) {
    const count = $('#import-count');
    const grid = $('#import-preview');
    grid.innerHTML = '';
    count.textContent = '';
    if (!keepPicked) {
        state.picked = [];
        state.importOffset = 0;
    }
    state.lastPicked = -1;
    if (!path) {
        renderPages(0, 0);
        renderPickedCount();
        return;
    }
    let listing;
    try {
        listing = await api('images', {path: path, offset: state.importOffset, limit: PAGE_SIZE});
    } catch (error) {
        renderPages(0, 0);
        renderPickedCount();
        return;                                          // папки нет — сообщение уже показано
    }
    state.importOffset = listing.offset;
    state.importTotal = listing.total;
    if (!listing.total) {
        count.textContent = t('import.empty');
        renderPages(0, 0);
        renderPickedCount();
        return;
    }
    count.textContent = t('import.found') + listing.total;
    renderPages(listing.offset, listing.total);
    listing.images.forEach((image, index) => {
        const figure = document.createElement('figure');
        figure.dataset.name = image.name;
        figure.dataset.index = index;
        const img = document.createElement('img');
        img.loading = 'lazy';
        img.draggable = false;                           // иначе рамка превращается в перетаскивание
        img.src = `/api/thumb?token=${TOKEN}&size=160&path=${encodeURIComponent(image.path)}`;
        const caption = document.createElement('figcaption');
        caption.textContent = image.name;
        figure.append(img, caption);
        figure.onclick = event => clickPicture(index, event);
        grid.append(figure);
    });
    renderPickedCount();
}

function renderPages(offset, total) {
    const pages = Math.ceil(total / PAGE_SIZE);
    const current = Math.floor(offset / PAGE_SIZE) + 1;
    $('#page-label').textContent = pages > 1 ? `${current} / ${pages}` : '';
    $('#page-prev').classList.toggle('hidden', pages < 2);
    $('#page-next').classList.toggle('hidden', pages < 2);
    $('#page-prev').disabled = offset === 0;
    $('#page-next').disabled = offset + PAGE_SIZE >= total;
}

/** Страницу листаем, выделение переживает переход: выбирать можно из разных мест папки. */
function turnPage(step) {
    state.importOffset = Math.max(0, state.importOffset + step * PAGE_SIZE);
    showImportPreview($('#import-from').value.trim(), true);
}

/* ---------- Выделение картинок ---------- */

/** Клик выбирает одну, ctrl добавляет, shift берёт всё от прошлой — как в проводнике. */
function clickPicture(index, event) {
    const figures = Array.from($('#import-preview').children);
    const name = figures[index].dataset.name;
    if (event.shiftKey && state.lastPicked >= 0) {
        const from = Math.min(state.lastPicked, index);
        const to = Math.max(state.lastPicked, index);
        const range = figures.slice(from, to + 1).map(figure => figure.dataset.name);
        state.picked = event.ctrlKey ? union(state.picked, range) : range;
    } else if (event.ctrlKey) {
        state.picked = state.picked.includes(name)
            ? state.picked.filter(picked => picked !== name) : state.picked.concat(name);
        state.lastPicked = index;
    } else {
        state.picked = state.picked.length === 1 && state.picked[0] === name ? [] : [name];
        state.lastPicked = index;
    }
    renderPicked();
}

function union(first, second) {
    return first.concat(second.filter(item => !first.includes(item)));
}

function renderPicked() {
    Array.from($('#import-preview').children).forEach(figure =>
        figure.classList.toggle('picked', state.picked.includes(figure.dataset.name)));
    renderPickedCount();
}

function renderPickedCount() {
    const shown = $('#import-preview').children.length;
    $('#import-picked').textContent = state.picked.length
        ? t('import.picked') + state.picked.length + ' / ' + state.importTotal
        : (shown ? t('import.pickedAll') : '');
    $('#import-clear').classList.toggle('hidden', !state.picked.length);
}

/**
 * Обводка рамкой: тянем от пустого места сетки и берём всё, что пересекли. С shift или ctrl
 * обведённое добавляется к уже выбранному.
 */
function startRubberBand(event) {
    const grid = $('#import-preview');
    if (event.button !== 0 || !grid.children.length || event.target.closest('figure')) {
        return;
    }
    const band = $('#band');
    const origin = {x: event.clientX, y: event.clientY};
    const base = event.shiftKey || event.ctrlKey ? state.picked.slice() : [];
    band.classList.remove('hidden');

    const move = moved => {
        const box = {
            left: Math.min(origin.x, moved.clientX),
            top: Math.min(origin.y, moved.clientY),
            right: Math.max(origin.x, moved.clientX),
            bottom: Math.max(origin.y, moved.clientY)
        };
        band.style.left = box.left + 'px';
        band.style.top = box.top + 'px';
        band.style.width = (box.right - box.left) + 'px';
        band.style.height = (box.bottom - box.top) + 'px';

        const touched = Array.from(grid.children).filter(figure => {
            const rect = figure.getBoundingClientRect();
            return rect.left < box.right && rect.right > box.left
                && rect.top < box.bottom && rect.bottom > box.top;
        }).map(figure => figure.dataset.name);
        state.picked = union(base, touched);
        renderPicked();
    };
    const stop = () => {
        band.classList.add('hidden');
        document.removeEventListener('mousemove', move);
        document.removeEventListener('mouseup', stop);
    };
    document.addEventListener('mousemove', move);
    document.addEventListener('mouseup', stop);
    event.preventDefault();
}

function showPlan(plan) {
    state.planId = plan.id;
    $('#plan-title').textContent = plan.title;
    const body = $('#plan-body');
    body.innerHTML = '';
    plan.notes.forEach(note => {
        const line = document.createElement('div');
        line.className = 'note';
        line.textContent = note;
        body.append(line);
    });
    if (!plan.changes.length) {
        body.insertAdjacentHTML('beforeend', `<p class="hint">${t('plan.nothing')}</p>`);
    }
    // Файлы правил показываем целиком — их немного, и содержимое важно. Картинок бывают сотни:
    // построчный список ничего не сообщает, кроме своей длины, поэтому сначала счёт по папкам.
    plan.changes.filter(change => change.kind === 'WRITE_TEXT').forEach(change => {
        body.append(changeLine(change));
        const pre = document.createElement('pre');
        pre.className = 'preview';
        pre.textContent = change.preview;
        body.append(pre);
    });

    const rest = plan.changes.filter(change => change.kind !== 'WRITE_TEXT');
    if (!rest.length) {
        return;
    }
    const byFolder = {};
    rest.forEach(change => {
        const folder = change.target.replace(/[\\/][^\\/]*$/, '');
        const counts = byFolder[folder] = byFolder[folder] || {written: 0, deleted: 0};
        counts[change.kind === 'DELETE' ? 'deleted' : 'written']++;
    });
    Object.keys(byFolder).sort().forEach(folder => {
        const line = document.createElement('div');
        line.className = 'change';
        const counts = byFolder[folder];
        line.innerHTML = `<span class="new">${counts.written}</span> ${t('plan.written')}`
            + ` · <span class="over">${counts.deleted}</span> ${t('plan.deleted')} — ${folder}`;
        body.append(line);
    });

    const folded = document.createElement('details');
    const summary = document.createElement('summary');
    summary.textContent = `${t('plan.everyFile')} (${rest.length})`;
    folded.append(summary);
    rest.forEach(change => folded.append(changeLine(change)));
    body.append(folded);
}

function changeLine(change) {
    const line = document.createElement('div');
    line.className = 'change';
    line.innerHTML = `<span class="${change.exists ? 'over' : 'new'}">${change.kind}</span> ${change.target}`;
    return line;
    $('#plan-status').textContent = '';
    $('#plan-apply').disabled = !plan.id;
    $('#plan-panel').classList.remove('hidden');
}

async function applyPlan() {
    if (!state.planId) {
        return;
    }
    const result = await api('apply', {id: state.planId});
    $('#plan-status').textContent = t('plan.applied') + result.written
        + (result.backup ? ' · ' + t('plan.backup') + result.backup : '');
    state.planId = null;
    $('#plan-apply').disabled = true;
    await refreshAudit();
}

/* ---------- Откат ---------- */

async function showBackups() {
    const data = await api('backups');
    const body = $('#backup-body');
    body.innerHTML = '';
    $('#backup-panel').classList.remove('hidden');
    if (!data.backups.length) {
        body.innerHTML = `<p class="hint">${t('backup.none')}</p>`;
        return;
    }
    data.backups.forEach(point => {
        const block = document.createElement('div');
        block.className = 'backup';
        block.innerHTML = `<div class="head">
                <b></b><span class="stamp"></span></div>
            <div class="items"></div>`;
        block.querySelector('b').textContent = point.title;
        block.querySelector('.stamp').textContent = `${point.stamp} · ${point.files} ${t('backup.files')}`;
        block.querySelector('.items').textContent = point.entries.join('\n');
        const button = document.createElement('button');
        button.className = 'small';
        button.textContent = t('action.restore');
        button.title = t('tip.restore');
        button.onclick = () => restore(point.stamp);
        block.querySelector('.head').append(button);
        body.append(block);
    });
}

async function restore(stamp) {
    if (!confirm(t('backup.confirm'))) {
        return;
    }
    const result = await api('restore', {stamp: stamp});
    toast(t('backup.done') + result.restored + t('backup.removed') + result.removed);
    await showBackups();
    await refreshAudit();
}

/**
 * Список слотов для импорта: свободные сверху, а внутри — наборы, где ванили осталось больше.
 * Заполненность набора подписана рядом, иначе непонятно, во что именно вставляешь.
 */
async function loadSlotList() {
    const data = await api('sets');
    const rows = [];
    data.sets.forEach(set => set.slots.forEach(slot => rows.push({
        name: slot.name,
        covered: slot.covered,
        share: set.total ? set.covered / set.total : 1,
        label: `${set.name} ${set.covered}/${set.total} · `
            + t(slot.covered ? 'slot.taken' : 'slot.free')
    })));
    rows.sort((a, b) => (a.covered - b.covered) || (a.share - b.share) || a.name.localeCompare(b.name));

    const list = $('#slot-list');
    list.innerHTML = '';
    rows.forEach(row => {
        const option = document.createElement('option');
        option.value = row.name;
        option.label = row.label;                        // datalist показывает подпись рядом с именем
        option.textContent = row.label;
        list.append(option);
    });
}

/* ---------- Wiring ---------- */

function switchTab(name) {
    document.querySelectorAll('nav button').forEach(b => b.classList.toggle('active', b.dataset.tab === name));
    document.querySelectorAll('.tab').forEach(s => s.classList.toggle('active', s.id === name));
}

document.querySelectorAll('nav button').forEach(button =>
    button.onclick = () => switchTab(button.dataset.tab));
document.querySelectorAll('[data-close]').forEach(button =>
    button.onclick = () => $('#' + button.dataset.close).classList.add('hidden'));

$('#lang').value = state.lang;
$('#lang').onchange = event => {
    state.lang = event.target.value;
    localStorage.setItem('sps-lang', state.lang);
    applyLanguage();
};
$('#refresh-audit').onclick = refreshAudit;
$('#show-backups').onclick = showBackups;
$('#fill-selected').onclick = () => planFill(state.openSet, state.pickedSlots);
$('#fix-overrides').onclick = planFix;
$('#import-plan').onclick = planImport;
$('#plan-apply').onclick = applyPlan;

$('#show-workshop').checked = state.showWorkshop;
$('#show-workshop').onchange = event => {
    state.showWorkshop = event.target.checked;
    localStorage.setItem('sps-workshop', state.showWorkshop ? '1' : '');
    if (state.found) {
        renderMods();
        renderCompanions();
    }
};

$('#import-from').value = localStorage.getItem('sps-import-from') || '';
$('#import-from').onchange = event => showImportPreview(event.target.value.trim());
$('#import-preview').onmousedown = startRubberBand;
$('#page-prev').onclick = () => turnPage(-1);
$('#page-next').onclick = () => turnPage(1);
$('#import-clear').onclick = () => {
    state.picked = [];
    state.lastPicked = -1;
    renderPicked();
};
$('#import-browse').onclick = () => openPicker($('#import-from').value.trim(), path => {
    $('#import-from').value = path;
    localStorage.setItem('sps-import-from', path);
    if (!$('#import-name').value.trim()) {
        $('#import-name').value = suggestSetName(path);
    }
    showImportPreview(path);
});
$('#picker-choose').onclick = () => {
    $('#picker-panel').classList.add('hidden');
    if (picker.onPick) {
        picker.onPick(picker.path);
    }
};
$('#scan-duplicates').onclick = () => startDuplicateScan();
$('#scan-cancel').onclick = async () => {
    await api('duplicates/cancel');
    showScanProgress(null);
};

applyLanguage();
loadSetup().catch(error => toast(String(error)));
