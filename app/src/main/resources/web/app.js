'use strict';

const TOKEN = new URLSearchParams(location.search).get('token') || '';

/**
 * Что было выбрано в прошлый раз. Хранит это приложение, а не браузер: стенд поднимается на
 * свободном порту, адрес каждый раз другой, а память браузера привязана к адресу целиком — из-за
 * этого мод, соседи и язык обнулялись при каждом запуске. Здесь только зеркало серверного файла:
 * читаем при старте, пишем по мере выбора.
 */
const settings = {};
const saved = (key, fallback) => settings[key] === undefined || settings[key] === ''
    ? (fallback === undefined ? '' : fallback) : settings[key];

function remember(key, value) {
    const text = value === null || value === undefined ? '' : String(value);
    if (settings[key] === text) {
        return;                                          // не гоняем запрос ради того же значения
    }
    settings[key] = text;
    api('settings/save', {key: key, value: text}, true).catch(() => {
        // не записалось — работе это не мешает, в следующий раз просто спросим заново
    });
}

/** Языки интерфейса: код и самоназвание. Сами тексты лежат в web/i18n/<код>.json. */
const LANGS = [
    {code: 'en', name: 'English'},
    {code: 'ru', name: 'Русский'},
    {code: 'de', name: 'Deutsch'},
    {code: 'es', name: 'Español'},
    {code: 'fr', name: 'Français'},
    {code: 'pt', name: 'Português'},
    {code: 'pt-BR', name: 'Português (Brasil)'},
    {code: 'ja', name: '日本語'},
    {code: 'ko', name: '한국어'},
    {code: 'zh-CN', name: '简体中文'}
];

/** Загруженные словари. Английский держим всегда: им закрываются пропуски в остальных переводах. */
const I18N = {};

async function loadLanguage(code) {
    if (I18N[code]) {
        return true;
    }
    try {
        const response = await fetch('/i18n/' + code + '.json');
        if (!response.ok) {
            return false;
        }
        I18N[code] = await response.json();
        return true;
    } catch (error) {
        return false;                                    // перевода нет — обойдёмся английским
    }
}

/** Приводит системный или браузерный тег к тому, что у нас есть: ru-RU к ru, zh к zh-CN. */
function matchLanguage(tag) {
    if (!tag) {
        return null;
    }
    const codes = LANGS.map(lang => lang.code);
    if (codes.includes(tag)) {
        return tag;
    }
    const short = tag.slice(0, 2);
    return codes.find(code => code === short)
        || codes.find(code => code.startsWith(short + '-')) || null;
}

/** Язык, на котором говорит браузер: до ответа сервера это лучшая догадка о языке пользователя. */
function browserLanguage() {
    for (const tag of (navigator.languages || [navigator.language || ''])) {
        const known = matchLanguage(tag);
        if (known) {
            return known;
        }
    }
    return 'en';
}

const state = {
    lang: browserLanguage(),
    showWorkshop: false,
    companions: [],
    found: null,
    openSet: null,
    openSlots: [],
    pickedSlots: [],
    pickedPortraits: [],
    hideDone: false,
    onPortraitPick: null,
    picked: [],
    lastPicked: -1,
    main: '',                                            // имя файла, помеченного главным

    importOffset: 0,
    importTotal: 0,
    pickedDupes: [],
    cutPicked: [],
    cutTotal: 0,
    cutRun: 0,
    cutTarget: null,
    cutSize: {},
    cutVersion: {},
    modelWarming: false,
    modelTimer: 0,
    sets: [],
    retouch: null,
    retouchMode: 'erase',
    shownIssues: [],
    renumber: true,
    game: null,
    mod: null,
    audit: null,
    planId: null
};

const t = key => ((I18N[state.lang] || {})[key] || (I18N.en || {})[key] || key);
const $ = sel => document.querySelector(sel);

/** Длиннее этого запрос не влезает в адрес надёжно: строка запроса сервера кончается на ~32 КБ. */
const LONG_QUERY = 8000;

/** quiet — ошибку разбирает вызывающий: например, запомненная папка просто исчезла с диска. */
async function api(path, params, quiet) {
    const query = new URLSearchParams(params || {}).toString();
    // длинное (аккуратную обводку в тысячи точек) шлём телом POST в том же формате —
    // сервер сливает тело с параметрами адреса, и для вызывающих разницы нет
    const response = query.length > LONG_QUERY
        ? await fetch('/api/' + path, {
            method: 'POST',
            headers: {'X-SPS-Token': TOKEN, 'Content-Type': 'application/x-www-form-urlencoded'},
            body: query
        })
        : await fetch('/api/' + path + (query ? '?' + query : ''),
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
    $('#show-backups').title += ' (Ctrl+Z)';             // сочетание одно на всех языках
    renderSelection();
    if (state.found) {
        renderMods();
        renderCompanions();
    }
    if (state.audit) {
        renderCoverage();
        renderIssues(state.audit.issues);
    }
    if ((state.sets || []).length) {
        renderSetList();                                 // в подписях наборов есть переводимые слова
    }
    renderMain();
}

function renderSelection() {
    const box = $('#selection');
    // откатывать нечего, пока не выбран мод: точки отката лежат внутри него
    $('#show-backups').disabled = !state.mod;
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
    const system = matchLanguage(state.found.systemLang);
    if (!saved('lang') && system && system !== state.lang
            && await loadLanguage(system)) {
        state.lang = system;
        $('#lang').value = system;
        applyLanguage();
    }
    const games = $('#games');
    games.innerHTML = '';
    const lastGame = saved('game');
    state.found.games.forEach(game => {
        const el = card(game.path, game.version || '', () => selectGame(game));
        if (game.path === lastGame) {
            el.classList.add('selected');
        }
        games.append(el);
    });
    // одну находим сами, а из нескольких берём ту, с которой работали прошлый раз
    const known = state.found.games.find(game => game.path === lastGame);
    if (known) {
        selectGame(known, true);
    } else if (state.found.games.length === 1) {
        selectGame(state.found.games[0], true);
    }
    renderMods();
    renderCompanions();
    browse('');

    // Прошлый мод возвращаем сам: без него пусты и покрытие, и списки на импорте, а понять,
    // что всё упирается в невыбранный мод, по пустому списку невозможно.
    const remembered = saved('mod');
    const knownMod = state.found.mods.concat(state.found.workshopMods || [])
        .find(mod => mod.path === remembered);
    if (knownMod && !state.mod) {
        selectMod(knownMod);
    }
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
    remember('companions', JSON.stringify(state.companions));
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
    remember('game', game.path);
    renderSelection();
    if (!silent) {
        toast(game.path);
    }
    trySelect();
}

function selectMod(mod) {
    state.mod = mod;
    remember('mod', mod.path);                           // вернёмся к нему при следующем запуске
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
        remember('companions', JSON.stringify(state.companions));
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
    // с чем сравнивать свой мод: сколько обликов даёт игроку один набор в самой игре
    const looks = set => `${set.set} — ${set.faces}×${set.outfits} = ${set.looks}`;
    $('#coverage-density').textContent = report.typicalSet
        ? t('coverage.typical1') + report.playableSets + t('coverage.typical2') + looks(report.typicalSet)
            + t('coverage.typical3') + looks(report.richestSet)
            + t('coverage.typical4') + (report.modPerSlot || '—') + t('coverage.typical5')
        : '';
    const body = $('#coverage-table tbody');
    body.innerHTML = '';
    // закрытый набор в работе больше не участвует, а места занимает столько же, сколько прочие
    const finished = set => set.total > 0 && set.covered >= set.total;
    const done = report.coverage.filter(finished).length;
    const shown = state.hideDone ? report.coverage.filter(set => !finished(set)) : report.coverage;
    // сказать, сколько убрано: пустая или короткая таблица не должна выглядеть недосчитавшейся
    $('#coverage-hidden').textContent = state.hideDone && done ? t('coverage.hidden') + done : '';
    shown.forEach(set => {
        const share = set.total ? set.covered / set.total : 0;
        const row = document.createElement('tr');
        // откуда набор: свой, базовый или из дополнения — у последнего он есть не у всех игроков
        const origin = set.own ? t('origin.mod') : set.dlc || t('origin.base');
        row.innerHTML = `
            <td>${set.set}</td>
            <td>${set.class}</td>
            <td class="${set.dlc && !set.own ? 'dlc' : 'base'}">${origin}</td>
            <td><span class="bar ${share === 1 ? '' : share === 0 ? 'empty' : 'partial'}">
                <span style="width:${Math.round(share * 100)}%"></span></span> ${set.covered}/${set.total}</td>
            <td class="missing">${set.missing.join(' ')}</td>
            <td></td>`;
        const fill = document.createElement('button');
        fill.className = 'small';
        fill.textContent = t('action.fill');
        fill.title = t('tip.fill');
        fill.onclick = () => planFill(set.set);
        const clean = document.createElement('button');
        clean.className = 'small danger';
        clean.textContent = t('action.clean');
        clean.title = t('tip.clean');
        clean.disabled = !set.covered;                   // мод сюда ничего не клал — снимать нечего
        clean.onclick = () => cleanSet(set);
        row.lastElementChild.append(fill, clean);
        const name = row.querySelector('td');
        name.title = t('tip.openSlots');
        name.onclick = () => openSlots(set);
        body.append(row);
    });
}

/** Первый уровень: слоты набора, по одному лицу на слот — столько же видит игрок в конструкторе. */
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
    state.openSlots = detail.slots;
    renderSlotGrid();
}

function renderSlotGrid() {
    const body = $('#slot-body');
    body.innerHTML = '';
    const grid = document.createElement('div');
    grid.className = 'grid slots';
    state.openSlots.forEach(slot => {
        const figure = document.createElement('figure');
        figure.className = 'slot' + (slot.covered ? '' : ' vanilla');
        const check = document.createElement('input');
        check.type = 'checkbox';
        check.checked = state.pickedSlots.includes(slot.name);
        check.onclick = event => event.stopPropagation();
        check.onchange = () => pickSlot(slot.name, check.checked);

        const face = slot.portraits[0];
        if (face) {
            const img = document.createElement('img');
            img.loading = 'lazy';
            img.src = `/api/thumb?token=${TOKEN}&size=160&path=${encodeURIComponent(face.path)}`;
            figure.append(img);
        } else {
            const empty = document.createElement('div');
            empty.className = 'empty';
            empty.textContent = t('slot.free');
            figure.append(empty);
        }
        const caption = document.createElement('figcaption');
        caption.append(check, document.createTextNode(' ' + slot.name
            + (slot.covered ? ` · ${slot.count}` : '')));
        figure.append(caption);
        figure.title = slot.covered ? t('tip.openSlot') : t('slot.empty');
        figure.onclick = () => openOneSlot(slot);
        grid.append(figure);
    });
    body.append(grid);
}

/** Второй уровень: все портреты одного слота и то, кому из ролей они достаются. */
async function openOneSlot(slot) {
    const body = $('#slot-body');
    body.innerHTML = '';
    const back = document.createElement('button');
    back.className = 'small';
    back.textContent = '‹ ' + t('action.backToSlots');
    back.onclick = renderSlotGrid;
    const head = document.createElement('h3');
    head.append(back, document.createTextNode(' ' + slot.name
        + (slot.covered ? ` — ${slot.count}` : ' — ' + t('slot.empty'))));
    body.append(head);

    state.pickedPortraits = [];
    state.onPortraitPick = null;
    if (slot.covered) {
        body.append(cleanTools(slot));                   // управление — над сеткой, а не под ней
        await renderRoles(body, slot.name);
    }

    const grid = document.createElement('div');
    grid.className = 'grid';
    slot.portraits.forEach(portrait => {
        const figure = document.createElement('figure');
        const img = document.createElement('img');
        img.loading = 'lazy';
        img.src = `/api/thumb?token=${TOKEN}&size=160&path=${encodeURIComponent(portrait.path)}`;
        img.onmouseenter = () => showZoom(img, portrait.path);
        img.onmouseleave = hideZoom;
        const caption = document.createElement('figcaption');
        const check = document.createElement('input');
        check.type = 'checkbox';
        check.onchange = () => pickPortrait(portrait.name, check.checked);
        caption.append(check, document.createTextNode(' ' + portrait.name));
        figure.append(img, caption);
        grid.append(figure);
    });
    body.append(grid);
}

/** Снять слот целиком или только отмеченные портреты — второе становится доступным по галочкам. */
function cleanTools(slot) {
    const tools = document.createElement('div');
    tools.className = 'toolbar';
    const whole = document.createElement('button');
    whole.className = 'small danger';
    whole.textContent = t('action.cleanSlot');
    whole.title = t('tip.cleanSlot');
    whole.onclick = () => cleanTargets([slot.name]);

    const picked = document.createElement('button');
    picked.className = 'small danger';
    picked.textContent = t('action.dropPicked');
    picked.title = t('tip.dropPicked');
    picked.disabled = true;
    picked.onclick = () => cleanTargets([slot.name], state.pickedPortraits);

    const hint = document.createElement('span');
    hint.className = 'note';
    hint.textContent = t('clean.hint');
    state.onPortraitPick = () => {
        picked.disabled = !state.pickedPortraits.length;
        hint.textContent = state.pickedPortraits.length
            ? t('slot.picked') + state.pickedPortraits.join(' ') : t('clean.hint');
    };
    tools.append(whole, picked, hint);
    return tools;
}

/**
 * Роли слота: правитель, командующий, чиновник, учёный, посланник и население. Ваниль различает
 * их одеждой на одной модели, у плоских картинок для этого есть условия внутри группы.
 */
async function renderRoles(body, slot) {
    const data = await api('roles', {slot: slot});
    const box = document.createElement('div');
    box.className = 'roles';
    const title = document.createElement('div');
    title.className = 'hint';
    title.textContent = t(data.applied ? 'roles.applied' : 'roles.suggested')
        + ' ' + t('roles.note') + ' ' + t('roles.multi');
    box.append(title);

    const chosen = {};
    const grid = document.createElement('div');
    grid.className = 'grid roles-grid';
    data.roles.forEach(role => {
        chosen[role.role] = role.portraits.slice();
        const figure = document.createElement('figure');
        const img = document.createElement('img');
        img.loading = 'lazy';
        const face = data.portraits.find(p => p.name === role.portraits[0]) || data.portraits[0];
        img.src = `/api/thumb?token=${TOKEN}&size=160&path=${encodeURIComponent(face.path)}`;
        img.onmouseenter = () => showZoom(img, face.path);
        img.onmouseleave = hideZoom;

        const caption = document.createElement('figcaption');
        caption.textContent = t('role.' + role.role);
        const picker = document.createElement('select');
        {
            // роли можно дать несколько лиц: игра будет выбирать из них, и роль не станет
            // одинаковой у всех носителей
            picker.multiple = true;
            picker.size = Math.min(5, data.portraits.length);
            data.portraits.forEach(portrait => {
                const option = document.createElement('option');
                option.value = portrait.name;
                option.textContent = portrait.name;
                option.selected = role.portraits.includes(portrait.name);
                picker.append(option);
            });
            picker.onchange = () => {
                const names = Array.from(picker.selectedOptions).map(option => option.value);
                chosen[role.role] = names.length ? names : [data.portraits[0].name];
                const picked = data.portraits.find(p => p.name === chosen[role.role][0]);
                img.src = `/api/thumb?token=${TOKEN}&size=160&path=${encodeURIComponent(picked.path)}`;
                img.onmouseenter = () => showZoom(img, picked.path);
                count.textContent = chosen[role.role].length > 1
                    ? `${chosen[role.role].length} ${t('roles.faces')}` : '';
            };
        }
        const count = document.createElement('figcaption');
        count.className = 'size';
        count.textContent = role.portraits.length > 1
            ? `${role.portraits.length} ${t('roles.faces')}` : '';
        figure.append(img, caption, picker, count);
        grid.append(figure);
    });
    box.append(grid);

    const apply = document.createElement('button');
    apply.className = 'small primary';
    apply.textContent = t('action.applyRoles');
    apply.title = t('tip.applyRoles');
    apply.onclick = () => planRoles(slot, chosen);
    box.append(apply);
    body.append(box);
}

async function planRoles(slot, chosen) {
    const map = Object.entries(chosen)
        .map(([role, names]) => `${role}:${names.join(',')}`).join('|');
    showPlan(await api('plan/roles', {slot: slot, map: map}));
}

/**
 * Очистка набора целиком. Свой набор мода снимается по имени — вместе с ним уходят и категория,
 * и название; ванильный набор снимать нечем, у него чистятся закрытые модом слоты.
 */
async function cleanSet(set) {
    if (set.own) {
        showPlan(await api('plan/clean', {targets: set.set}));
        return;
    }
    const detail = await api('set', {name: set.set});
    const closed = detail.slots.filter(slot => slot.covered).map(slot => slot.name);
    if (!closed.length) {
        toast(t('clean.nothing'));
        return;
    }
    showPlan(await api('plan/clean', {targets: closed.join('|')}));
}

/** @param only имена портретов; пусто — цель целиком */
async function cleanTargets(targets, only) {
    if (!targets.length) {
        return;
    }
    showPlan(await api('plan/clean', {targets: targets.join('|'), only: (only || []).join('|')}));
}

/** Отмеченные слоты, которые мод и правда закрыл: ванильный очищать нечем. */
function pickedClosed() {
    return state.pickedSlots.filter(name =>
        (state.openSlots.find(slot => slot.name === name) || {}).covered);
}

function pickPortrait(name, picked) {
    state.pickedPortraits = state.pickedPortraits.filter(portrait => portrait !== name);
    if (picked) {
        state.pickedPortraits.push(name);
    }
    if (state.onPortraitPick) {
        state.onPortraitPick();                          // счётчик меняем на месте, сетку не трогаем
    }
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
    $('#clean-selected').disabled = !pickedClosed().length;
}

/* ---------- Issues ---------- */

/** Что утилита умеет собрать сама — кнопка появляется прямо у проблемы, а не отдельно в панели. */
const FIXES = {
    TEXTURE_OVER_ENTITY: () => planFix(),
    VANILLA_PREVIEW: () => planFix(),
    FOLDER_CLASHES_WITH_VANILLA: () => planFolders()
};

/** Цвет и порядок задаёт серьёзность: ошибка — не работает, предупреждение — работает не так. */
const SEVERITY = {ERROR: {order: 0, css: 'error'}, WARNING: {order: 1, css: 'warn'},
    INFO: {order: 2, css: 'info'}};
/** Длинный список прячем под раскрывающийся заголовок: имён бывает под сотню. */
const LIST_LIMIT = 8;
/** До скольких картинок правку показываем сеткой превью, а не счётом по папкам. */
const PLAN_PREVIEW_LIMIT = 40;

/**
 * Пропорции портрета: ширина, делённая на высоту. Границы взяты из работающих модов — у Anime
 * Girls высота всегда 380, восемь картинок из десяти лежат между 1.0 и 2.07, а самый частый
 * размер 496×380, то есть 1.3. Дальше портрет в ряду начинает выделяться шириной.
 */
const RATIO_GOOD = [1.0, 1.6];
const RATIO_FAIR = [0.8, 2.1];

/** Подпись с размерами: цвет говорит, насколько картинка попадает в привычный формат. */
function sizeCaption(size) {
    const caption = document.createElement('figcaption');
    caption.className = 'size';
    if (!size) {
        return caption;
    }
    const ratio = size.targetWidth / size.targetHeight;
    const grade = ratio >= RATIO_GOOD[0] && ratio <= RATIO_GOOD[1] ? 'good'
        : ratio >= RATIO_FAIR[0] && ratio <= RATIO_FAIR[1] ? 'fair' : 'poor';
    caption.classList.add(grade);
    caption.title = t('size.' + grade);
    caption.textContent = size.width === size.targetWidth && size.height === size.targetHeight
        ? `${size.width}×${size.height}`
        : `${size.width}×${size.height} → ${size.targetWidth}×${size.targetHeight}`;
    return caption;
}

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
            toggle.id = 'toggle-dupes';
            toggle.onclick = () => {
                state.pickedDupes = toggle.dataset.allPicked ? [] : all;
                // отмечаем прямо в разметке, чтобы не перерисовывать раскрытый список
                items.querySelectorAll('input[type=checkbox]').forEach((box, at) =>
                    box.checked = state.pickedDupes.includes(all[at]));
                refreshDupeButtons();
            };
            const renumber = document.createElement('label');
            renumber.className = 'inline';
            renumber.title = t('tip.renumber');
            const renumberBox = document.createElement('input');
            renumberBox.type = 'checkbox';
            renumberBox.checked = state.renumber;
            renumberBox.onchange = () => {
                state.renumber = renumberBox.checked;
                remember('renumber', state.renumber ? '1' : '0');
            };
            const renumberText = document.createElement('span');
            renumberText.textContent = t('action.renumber');
            renumber.append(renumberBox, renumberText);

            const fix = document.createElement('button');
            fix.className = 'small primary';
            fix.id = 'fix-dupes';
            fix.title = t('tip.fixThis');
            fix.onclick = () => planDuplicates(state.pickedDupes);
            heading.append(renumber, toggle, fix);
            queueMicrotask(refreshDupeButtons);          // счёт проставим, когда блок уже в разметке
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

/** Галочка меняет только счёт на кнопках: перерисовка блока захлопывала бы раскрытый список. */
function pickDupe(path, picked) {
    state.pickedDupes = state.pickedDupes.filter(known => known !== path);
    if (picked) {
        state.pickedDupes.push(path);
    }
    refreshDupeButtons();
}

function refreshDupeButtons() {
    const fix = $('#fix-dupes');
    const toggle = $('#toggle-dupes');
    if (!fix || !toggle) {
        return;
    }
    const all = (state.shownIssues || []).filter(issue => issue.type === 'DUPLICATE_IMAGE')
        .map(issue => issue.subject);
    const allPicked = all.length > 0 && all.every(path => state.pickedDupes.includes(path));
    fix.textContent = `${t('action.fixPicked')} (${state.pickedDupes.length})`;
    fix.disabled = !state.pickedDupes.length;
    toggle.textContent = t(allPicked ? 'action.pickNone' : 'action.pickAll');
    toggle.dataset.allPicked = allPicked ? '1' : '';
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
    showZoomSrc(anchor, `/api/thumb?token=${TOKEN}&size=360&path=${encodeURIComponent(path)}`);
}

/** У вырезанной фигуры файла ещё нет, поэтому увеличение берёт её по своему адресу. */
function showZoomSrc(anchor, src) {
    const zoom = $('#zoom');
    zoom.innerHTML = '';
    const big = document.createElement('img');
    big.src = src;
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

/* ---------- Нарезка листов ---------- */

/**
 * Листы разбираются по одному, а не папкой целиком: на сорок картинок уходит около минуты, и всё
 * это время страница должна показывать, что происходит, а не молчать. Заодно готовые фигуры видно
 * сразу — можно начинать отмечать, пока остальное считается.
 */
async function runCutout() {
    const from = $('#cutout-from').value.trim();
    if (!from) {
        return;
    }
    const result = $('#cutout-result');
    result.innerHTML = '';
    state.cutPicked = [];
    state.cutTotal = 0;
    state.cutSize = {};
    state.cutVersion = {};
    renderCutCount();

    let listing;
    try {
        listing = await api('cutout/sheets', {from: from});
    } catch (error) {
        return;                                          // папки нет — сообщение уже показано
    }
    if (!listing.sheets.length) {
        $('#cutout-progress').textContent = t('import.empty');
        return;
    }
    const run = state.cutRun = (state.cutRun || 0) + 1;
    const params = {
        tolerance: $('#cutout-tolerance').value,
        min: $('#cutout-min').value,
        holes: $('#cutout-holes').checked ? '1' : '0',
        engine: $('#cutout-engine').value
    };
    // Блоки под листы заводим заранее: ответы приходят вразнобой, а на странице листы должны
    // стоять в порядке списка. Каждый ответ заполняет свой блок, а не дописывается в конец.
    const slots = listing.sheets.map(sheet => {
        const block = document.createElement('div');
        block.className = 'sheet';
        const head = document.createElement('div');
        head.className = 'head';
        head.textContent = sheet.name;
        block.append(head);
        $('#cutout-result').append(block);
        return block;
    });
    // Несколько листов в полёте разом: пул сервера — 4 потока, один оставляем миниатюрам,
    // иначе превью замрут до конца разбора. Нейросеть — по одному: сессия модели одна,
    // параллель дала бы не скорость, а очередь и сотни лишних мегабайт на буферы.
    const width = params.engine === 'neural' ? 1 : 3;
    let done = 0;
    let next = 0;
    const worker = async () => {
        while (state.cutRun === run && next < listing.sheets.length) {
            const at = next++;
            try {
                const sheet = await api('cutout/sheet',
                    Object.assign({path: listing.sheets[at].path}, params));
                if (state.cutRun !== run) {
                    return;                              // разбор перезапущен, ответ уже ничей
                }
                renderCutSheet(sheet, slots[at]);
            } catch (error) {
                // лист не прочитался: гасит только себя, разбор продолжается
            }
            if (state.cutRun === run) {
                $('#cutout-progress').textContent = `${++done} / ${listing.sheets.length}`;
            }
        }
    };
    await Promise.all(Array.from({length: Math.min(width, listing.sheets.length)}, worker));
    if (state.cutRun !== run) {
        return;
    }
    $('#cutout-progress').textContent = `${t('cutout.done')}${state.cutTotal}`;
}

function renderCutSheet(sheet, block) {
    const head = block.querySelector('.head');

    if (sheet.skipped) {
        const why = document.createElement('span');
        why.className = 'note';
        why.textContent = t('cutout.skip.' + sheet.skipped);
        head.append(why);
        return;
    }

    const grid = document.createElement('div');
    grid.className = 'grid cut';
    sheet.pieces.forEach(piece => {
        state.cutPicked.push(piece.name);
        state.cutSize[piece.name] = {width: piece.width, height: piece.height};
        state.cutTotal++;
        grid.append(cutFigure(piece));
    });
    block.append(grid);
    renderCutCount();
}

function cutFigure(piece) {
    const figure = document.createElement('figure');
    figure.className = 'picked';
    figure.dataset.name = piece.name;
    const img = document.createElement('img');
    img.src = cutSrc(piece.name, 160);
    img.loading = 'lazy';
    img.onmouseenter = () => showZoomSrc(img, cutSrc(piece.name, 360));
    img.onmouseleave = hideZoom;
    const caption = document.createElement('figcaption');
    caption.textContent = `${piece.width}×${piece.height}`;
    const fix = document.createElement('button');
    fix.className = 'small';
    fix.textContent = t('action.retouch');
    fix.title = t('tip.retouch');
    fix.onclick = event => {
        event.stopPropagation();                         // правка — не выбор, галочку не трогаем
        openRetouch(piece.name);
    };
    figure.append(img, caption, fix);
    figure.onclick = () => pickCut(piece.name, !state.cutPicked.includes(piece.name));
    return figure;
}

/** Правка меняет картинку, а адрес остаётся прежним: без метки браузер показал бы старое. */
function cutSrc(name, size) {
    const stamp = (state.cutVersion || {})[name] || 0;
    return `/api/cutout/piece?token=${TOKEN}&size=${size}&v=${stamp}&name=${encodeURIComponent(name)}`;
}

/** Отмечаем поштучно: на листе рядом с персонажем попадаются гриб, веточка и подпись художника. */
function pickCut(name, picked) {
    state.cutPicked = state.cutPicked.filter(known => known !== name);
    if (picked) {
        state.cutPicked.push(name);
    }
    Array.from(document.querySelectorAll('#cutout-result figure'))
        .filter(figure => figure.dataset.name === name)
        .forEach(figure => figure.classList.toggle('picked', picked));
    renderCutCount();
}

function pickEveryCut(picked) {
    const figures = Array.from(document.querySelectorAll('#cutout-result figure'));
    state.cutPicked = picked ? figures.map(figure => figure.dataset.name) : [];
    figures.forEach(figure => figure.classList.toggle('picked', picked));
    renderCutCount();
}

function renderCutCount() {
    $('#cutout-picked').textContent = state.cutTotal
        ? `${t('cutout.picked')}${state.cutPicked.length} / ${state.cutTotal}` : '';
    $('#cutout-save').disabled = !state.cutPicked.length;
}

/* ---------- Нейросеть ---------- */

/**
 * Модель не встроена в приложение: вместе с рантаймом она весит под три сотни мегабайт, а нужна
 * не всем — заливка разбирает большинство листов и делает это в сотни раз быстрее. Поэтому её
 * качают по требованию, и до тех пор в этом месте стоит кнопка, а не ошибка.
 */
async function refreshModel(loud) {
    let model;
    try {
        model = await api('cutout/model', {}, true);
    } catch (error) {
        return null;
    }
    const label = $('#model-state');
    const button = $('#model-download');
    // допуск и просветы — это про заливку по цвету, нейросети они ничего не говорят
    const neural = $('#cutout-engine').value === 'neural';
    $('#cutout-tolerance').disabled = neural;
    $('#cutout-holes').disabled = neural;
    if (model.ready) {
        button.classList.add('hidden');
        // Выбрали нейросеть — поднимаем её заранее, пока пользователь ещё выбирает листы:
        // иначе первый лист платит секунды за подъём рантайма. Просьба о прогреве — одна,
        // дальше только спрашиваем состояние; режущим по цвету модель не поднимаем вовсе.
        if (neural && !model.warm) {
            if (!state.modelWarming) {
                state.modelWarming = true;
                api('cutout/model/warm', {}, true).catch(() => {});
            }
            label.textContent = t('model.warming');
            clearTimeout(state.modelTimer);              // опросчик один, сколько бы раз ни звали
            state.modelTimer = setTimeout(() => refreshModel(true), 1500);
        } else {
            state.modelWarming = false;
            label.textContent = loud && model.warm ? t('model.ready') : '';
        }
    } else if (model.downloading) {
        label.textContent = `${t('model.downloading')}${model.done} / ${model.total} ${t('model.mb')}`;
        button.classList.add('hidden');
        clearTimeout(state.modelTimer);
        state.modelTimer = setTimeout(() => refreshModel(true), 1500);
    } else {
        state.modelWarming = false;
        label.textContent = model.error || `${t('model.need')}${model.megabytes} ${t('model.mb')}`;
        button.classList.toggle('hidden', $('#cutout-engine').value !== 'neural');
    }
    return model;
}

async function downloadModel() {
    await api('cutout/model/download');
    refreshModel(true);
}

/* ---------- Правка фигуры ---------- */

/**
 * Доводка щелчком. Дальше цвета автоматика не видит: трава у ног, рамка листа и подпись художника
 * для неё такая же краска, как платье. Здесь по фигуре щёлкает человек — и одного щелчка хватает.
 */
function openRetouch(name) {
    state.retouch = name;
    $('#retouch-title').textContent = name;
    $('#retouch-panel').classList.remove('hidden');
    drawRetouch();
}

function drawRetouch() {
    const body = $('#retouch-body');
    body.innerHTML = '';
    const img = document.createElement('img');
    img.className = 'canvas';
    img.src = cutSrc(state.retouch, 512);
    img.draggable = false;
    if (lassoMode()) {
        img.onmousedown = event => startLasso(img, event);
    } else if (boxMode()) {
        img.onmousedown = event => startRetouchBox(img, event);
    } else {
        img.onclick = event => retouchAt(img, event);
    }
    body.append(img);
}

function boxMode() {
    return state.retouchMode === 'crop' || state.retouchMode === 'wipe';
}

function lassoMode() {
    return state.retouchMode === 'lasso' || state.retouchMode === 'lassowipe'
            || state.retouchMode === 'take';
}

/**
 * Обводка от руки. Рамка бессильна, когда двое персонажей стоят внахлёст: прямоугольник вокруг
 * одного заденет второго. Обводка идёт по контуру, и ею же можно отселить соседа в свою картинку.
 */
function startLasso(img, event) {
    event.preventDefault();
    const box = img.getBoundingClientRect();
    const size = state.cutSize[state.retouch];
    if (!size) {
        return;
    }
    const trace = document.createElement('canvas');
    trace.className = 'trace';
    trace.width = Math.round(box.width);
    trace.height = Math.round(box.height);
    trace.style.width = box.width + 'px';
    trace.style.height = box.height + 'px';
    $('#retouch-body').append(trace);
    const pen = trace.getContext('2d');
    pen.strokeStyle = '#5aa9e6';
    pen.lineWidth = 2;
    pen.beginPath();

    // След рисуем на каждое движение — линия должна быть плавной. А в запрос точка попадает,
    // только отойдя от прошлой записанной: мышь даёт сотни событий в секунду, и медленная
    // аккуратная обводка иначе выросла бы в тысячи точек и десятки килобайт адреса.
    const GRAIN = 3;                                     // пикселей исходной картинки
    const points = [];
    const add = (at, always) => {
        const x = at.clientX - box.left;
        const y = at.clientY - box.top;
        pen.lineTo(x, y);
        pen.stroke();
        const px = Math.round(x * size.width / box.width);
        const py = Math.round(y * size.height / box.height);
        const last = points.length - 2;
        if (!always && points.length
                && Math.abs(px - points[last]) < GRAIN && Math.abs(py - points[last + 1]) < GRAIN) {
            return;
        }
        points.push(px, py);
    };
    add(event, true);
    const move = at => add(at, false);
    const up = async at => {
        document.removeEventListener('mousemove', move);
        document.removeEventListener('mouseup', up);
        trace.remove();
        add(at, true);                                   // последняя точка — всегда: контур замыкается ею
        if (points.length < 6) {
            return;                                      // не обводка, а случайный щелчок
        }
        if (state.retouchMode === 'take') {
            await splitOut(points.join(','));
        } else {
            // одна и та же обводка читается наоборот: 'lasso' оставляет обведённое,
            // 'lasso-wipe' стирает его — за соседа, попавшего под линию
            const how = state.retouchMode === 'lassowipe' ? 'lasso-wipe' : 'lasso';
            await applyRetouch(how, 0, 0, 0, 0, points.join(','));
        }
    };
    document.addEventListener('mousemove', move);
    document.addEventListener('mouseup', up);
}

/** Отделяет обведённое — или всё, что уже распалось, — в самостоятельные фигуры. */
async function splitOut(points) {
    let result;
    try {
        result = await api('cutout/split', {name: state.retouch, points: points || ''});
    } catch (error) {
        return;                                          // делить нечего — сообщение показано
    }
    const grid = Array.from(document.querySelectorAll('#cutout-result figure'))
        .find(figure => figure.dataset.name === result.from);
    result.pieces.forEach(piece => {
        state.cutSize[piece.name] = {width: piece.width, height: piece.height};
        state.cutPicked.push(piece.name);
        state.cutTotal++;
        const figure = cutFigure(piece);
        if (grid) {
            grid.parentNode.insertBefore(figure, grid.nextSibling);
        } else {
            $('#cutout-result').append(figure);
        }
    });
    renderCutCount();
    toast(t('retouch.made') + result.pieces.length);
}

/**
 * Обвести рамкой. Когда трава у ног и подпись срослись с фигурой в одно пятно, по точкам их не
 * разобрать — зато обвести персонажа мышью занимает одно движение.
 */
function startRetouchBox(img, event) {
    event.preventDefault();
    const band = $('#band');
    const from = {x: event.clientX, y: event.clientY};
    const move = at => {
        const left = Math.min(from.x, at.clientX);
        const top = Math.min(from.y, at.clientY);
        band.style.left = left + 'px';
        band.style.top = top + 'px';
        band.style.width = Math.abs(at.clientX - from.x) + 'px';
        band.style.height = Math.abs(at.clientY - from.y) + 'px';
        band.classList.remove('hidden');
    };
    const up = async at => {
        document.removeEventListener('mousemove', move);
        document.removeEventListener('mouseup', up);
        band.classList.add('hidden');
        const box = img.getBoundingClientRect();
        const size = state.cutSize[state.retouch];
        if (!size || Math.abs(at.clientX - from.x) < 4 || Math.abs(at.clientY - from.y) < 4) {
            return;                                      // случайный щелчок, а не рамка
        }
        const scaleX = size.width / box.width;
        const scaleY = size.height / box.height;
        const left = Math.round((Math.min(from.x, at.clientX) - box.left) * scaleX);
        const top = Math.round((Math.min(from.y, at.clientY) - box.top) * scaleY);
        await applyRetouch(state.retouchMode, Math.max(0, left), Math.max(0, top),
            Math.round(Math.abs(at.clientX - from.x) * scaleX),
            Math.round(Math.abs(at.clientY - from.y) * scaleY));
    };
    document.addEventListener('mousemove', move);
    document.addEventListener('mouseup', up);
}

/** Щелчок по картинке — это точка на самой фигуре: пересчитываем через её настоящий размер. */
async function retouchAt(img, event) {
    const box = img.getBoundingClientRect();
    const size = state.cutSize[state.retouch];
    if (!size) {
        return;
    }
    const x = Math.round((event.clientX - box.left) / box.width * size.width);
    const y = Math.round((event.clientY - box.top) / box.height * size.height);
    const mode = event.altKey ? 'restore' : state.retouchMode;
    await applyRetouch(mode, x, y);
}

async function applyRetouch(mode, x, y, width, height, points) {
    let piece;
    try {
        piece = await api('cutout/edit', {
            name: state.retouch, mode: mode, x: x, y: y,
            w: width || 0, h: height || 0, points: points || '',
            tolerance: $('#retouch-tolerance').value
        });
    } catch (error) {
        return;                                          // фигуры уже нет — сообщение показано
    }
    afterRetouch(piece);
}

function afterRetouch(piece) {
    state.cutSize[piece.name] = {width: piece.width, height: piece.height};
    state.cutVersion[piece.name] = (state.cutVersion[piece.name] || 0) + 1;
    $('#retouch-undo').disabled = !piece.undo;
    drawRetouch();
    // в общем списке та же фигура: показываем её заново, чтобы правка была видна и там
    Array.from(document.querySelectorAll('#cutout-result figure'))
        .filter(figure => figure.dataset.name === piece.name)
        .forEach(figure => {
            figure.querySelector('img').src = cutSrc(piece.name, 160);
            figure.querySelector('figcaption').textContent = `${piece.width}×${piece.height}`;
        });
}

async function undoRetouch() {
    if (!state.retouch) {
        return;
    }
    try {
        afterRetouch(await api('cutout/undo', {name: state.retouch}));
    } catch (error) {
        // отменять нечего — сообщение уже показано
    }
}

function setRetouchMode(mode) {
    state.retouchMode = mode;
    ['erase', 'keep', 'restore', 'crop', 'wipe', 'lasso', 'lassowipe', 'take'].forEach(known =>
        $('#retouch-' + known).classList.toggle('active', known === mode));
    drawRetouch();                                       // рамка, обводка и щелчок — разные события
}

async function planCutout() {
    suggestCutTarget();                                  // поле могли и не тронуть — подставим сами
    const to = $('#cutout-to').value.trim();
    state.cutTarget = to;                                // после записи оттуда сразу пойдёт импорт
    showPlan(await api('plan/cutout', {to: to, pieces: state.cutPicked.join('|')}));
}

/**
 * По умолчанию кладём рядом с листами: мод в нарезке не участвует вовсе — арт лежит своей папкой,
 * и результат нужен там же, а не внутри мода, откуда его заодно залило бы в мастерскую. Повторный
 * разбор нарезанное за листы не примет: обход папки нерекурсивный.
 */
function defaultCutTarget() {
    // пока папка листов не названа — прежнее место, рядом с модом; state.mod здесь весь найденный
    // мод, а не путь: обращение к нему как к строке роняло обработчик, и «Обзор» молча не работал
    const base = $('#cutout-from').value.trim() || (state.mod ? state.mod.path : '');
    if (!base) {
        return '';
    }
    const path = base.replace(/[\\/]+$/, '');
    return path + (path.includes('\\') ? '\\' : '/') + 'cutout';
}

/**
 * Показывает будущую папку вывода сразу, как стала известна папка листов, — до разбора, а не в
 * момент планирования: куда всё пойдёт, видно ещё до первого нажатия. Вписанное руками не трогаем,
 * поэтому подставляем, только пока поле пусто или в нём стоит прежнее наше же значение (его и
 * помним отдельно, чтобы отличить своё от чужого и после перезапуска).
 */
/**
 * Путь вывода, названный человеком. Запоминаем его и забываем прежнее авто-значение: дальше
 * автоподстановка этот выбор не тронет, даже если папку листов потом сменят.
 */
function keepCutTarget(path) {
    remember('cutout-to', path);
    remember('cutout-to-auto', '');
}

function suggestCutTarget() {
    const now = $('#cutout-to').value.trim();
    if (now && now !== saved('cutout-to-auto')) {
        return;                                          // выбрано руками — не подменяем
    }
    const target = defaultCutTarget();
    if (!target || target === now) {
        return;
    }
    $('#cutout-to').value = target;
    remember('cutout-to', target);
    remember('cutout-to-auto', target);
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

/** Переименовать папки, которые движок путает с ванильными. */
async function planFolders() {
    showPlan(await api('plan/folders'));
}

async function planFix() {
    const plan = await api('plan/fix');
    showPlan(plan.changes.length ? plan : Object.assign({}, plan, {notes: [t('fix.nothing')]}));
}

async function planImport() {
    // Имя нужно только файлам мода, игру оно не касается — поэтому в обычном режиме его
    // не спрашиваем вовсе: набор тут не создаётся, а замещается ванильный слот, и придумывать
    // «имя набора» в этом месте было приглашением ошибиться.
    const named = $('#import-mode-named').checked;
    const fresh = $('#import-mode-new').checked;
    const append = $('#import-mode-add').checked;
    const set = chosenSet();
    showPlan(await api('plan/import', {
        from: $('#import-from').value.trim(),
        name: named || fresh ? $('#import-name').value.trim() : '',
        slot: $('#import-slot').value,                   // из списка, руками уже не вписывают
        mode: fresh ? 'new' : append ? 'add' : 'replace',
        // дополняем то, что нашлось в моде: свой набор целиком или уже закрытый слот
        target: append ? (set && set.own ? set.name : $('#import-slot').value) : '',
        class: fresh ? $('#import-class').value : '',
        title: fresh ? $('#import-title').value.trim() : '',
        main: state.main,                                // пусто — главным остаётся первый, как и было
        files: state.picked.join('|')                    // пусто — берём всю папку
    }));
}

function chosenSet() {
    return (state.sets || []).find(entry => entry.name === $('#import-set').value);
}

/** Своё имя спрашиваем только у того, кто сам его выбрал. */
/**
 * Четыре разных дела, и путать их нельзя. Замена перехватывает ванильный облик — своих слотов у
 * игрока не прибавляется. Свой набор, наоборот, ваниль не трогает и добавляет расу в конструктор,
 * поэтому там спрашивают не слот, а класс вида и название, которое игрок увидит. Дополнение же
 * ничего не создаёт: оно дописывает портреты туда, куда мод уже писал, и потому спрашивает не
 * «куда перехватить», а «что дополнить».
 */
function renderImportMode() {
    const named = $('#import-mode-named').checked;
    const fresh = $('#import-mode-new').checked;
    const append = $('#import-mode-add').checked;
    $('#import-name-row').classList.toggle('hidden', !named && !fresh);
    $('#import-new-row').classList.toggle('hidden', !fresh);
    $('#import-slot-row').classList.toggle('hidden', fresh);
    const label = $('#import-slot-label');
    label.dataset.i18n = append ? 'import.appendWhat' : 'import.slot';
    label.textContent = t(label.dataset.i18n);
    if (fresh) {
        renderClasses();
        $('#import-slot-note').textContent = '';
        $('#import-slot-note').classList.remove('warn');
        $('#import-plan').disabled = false;
        return;
    }
    renderSetList();
}

/** Классы видов берём из самой игры: их список меняется от версии к версии и от DLC. */
function renderClasses() {
    const list = $('#import-class');
    if (list.options.length) {
        return;
    }
    const classes = [...new Set((state.sets || []).map(set => set.class).filter(Boolean))].sort();
    classes.forEach(name => {
        const option = document.createElement('option');
        option.value = name;
        option.textContent = name;
        list.append(option);
    });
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
        state.main = '';                                 // папка сменилась — прежний главный не про неё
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
        // пометка главного: не выбор картинки, а отдельное решение, поэтому у неё своя кнопка
        const mark = document.createElement('button');
        mark.className = 'main-mark small';
        mark.textContent = '★';
        mark.dataset.tip = 'tip.mainPortrait';           // подсказка переживёт смену языка
        mark.title = t('tip.mainPortrait');
        mark.onclick = event => {
            event.stopPropagation();                     // щелчок по звезде не меняет выбор картинок
            state.main = state.main === image.name ? '' : image.name;
            renderMain();
        };
        figure.append(img, caption, sizeCaption(image.size), mark);
        figure.onclick = event => clickPicture(index, event);
        grid.append(figure);
    });
    renderMain();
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

/**
 * Кто главный. Обложки набора в игре нет, поэтому пометка идёт в два места сразу: default слота и
 * первое имя в списке набора. Пока никого не пометили, всё как раньше — ведёт первая картинка.
 */
function renderMain() {
    Array.from($('#import-preview').children).forEach(figure =>
        figure.classList.toggle('main', figure.dataset.name === state.main));
    $('#import-main').textContent = state.main ? t('import.mainIs') + state.main : '';
    $('#import-main-clear').classList.toggle('hidden', !state.main);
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
    // Пустой план панелью не показываем: получилось бы окно с недоступной кнопкой «Применить»
    // и без объяснения, почему она недоступна.
    if (!plan.changes.length) {
        toast(plan.notes.length ? plan.notes[0] : t('plan.nothing'));
        return;
    }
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
    // Файлы правил показываем целиком — их немного, и содержимое важно. Картинок бывают сотни:
    // построчный список ничего не сообщает, кроме своей длины, поэтому сначала счёт по папкам.
    plan.changes.filter(change => change.kind === 'WRITE_TEXT').forEach(change => {
        body.append(changeLine(change));
        const pre = document.createElement('pre');
        pre.className = 'preview';
        pre.textContent = change.preview;
        body.append(pre);
    });

    // Картинки, которые уедут в мод, показываем как есть: имя файла ничего не говорит о том,
    // что увидит игрок. Сотнями их не разглядывают, поэтому сетка только для небольшой правки.
    const pictures = plan.changes.filter(change => change.kind === 'WRITE_IMAGE' && change.source);
    if (pictures.length && pictures.length <= PLAN_PREVIEW_LIMIT) {
        const grid = document.createElement('div');
        grid.className = 'grid sized';
        pictures.forEach(change => {
            const figure = document.createElement('figure');
            const img = document.createElement('img');
            img.loading = 'lazy';
            img.src = `/api/thumb?token=${TOKEN}&size=160&path=${encodeURIComponent(change.source)}`;
            img.onmouseenter = () => showZoom(img, change.source);
            img.onmouseleave = hideZoom;
            if (change.size) {
                // ширину держим в пропорции будущего портрета: слишком узкие и слишком широкие
                // картинки видно сразу, ещё до записи в мод
                img.style.width = Math.round(150 * change.size.targetWidth / change.size.targetHeight) + 'px';
            }
            const caption = document.createElement('figcaption');
            caption.textContent = change.target.split(/[\\/]/).pop();
            figure.append(img, caption, sizeCaption(change.size));
            grid.append(figure);
        });
        body.append(grid);
    }

    const rest = plan.changes.filter(change => change.kind !== 'WRITE_TEXT');
    if (rest.length) {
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

    $('#plan-status').textContent = '';
    $('#plan-apply').disabled = !plan.id;
    $('#plan-panel').classList.remove('hidden');
}

function changeLine(change) {
    const line = document.createElement('div');
    line.className = 'change';
    line.innerHTML = `<span class="${change.exists ? 'over' : 'new'}">${change.kind}</span> ${change.target}`;
    return line;
}

async function applyPlan() {
    if (!state.planId) {
        return;
    }
    const result = await api('apply', {id: state.planId});
    state.planId = null;
    // мод изменился: прежние копии уже удалены, и отмеченные пути ведут в никуда
    state.pickedDupes = [];
    // Панель закрываем: её список описывает то, что уже сделано, а кнопка «Применить» осталась бы
    // серой посреди окна. Что получилось — говорим сообщением, вернуться можно через откат.
    $('#plan-apply').disabled = true;
    $('#plan-panel').classList.add('hidden');
    toast(t('plan.applied') + result.written + t('plan.appliedRemoved') + result.deleted);
    await loadSlotList();                                // закрытый слот уходит из списка свободных
    // нарезанные портреты только что легли на диск — дальше их импортируют, папка уже известна
    if (state.cutTarget) {
        $('#import-from').value = state.cutTarget;
        remember('import-from', state.cutTarget);
        await showImportPreview(state.cutTarget);
        state.cutTarget = null;
    }
    await refreshAudit();
    // открытая панель слотов описывает мод до правки: очищенный слот должен стать в ней ванильным
    if (state.openSet && !$('#slot-panel').classList.contains('hidden')) {
        state.openSlots = (await api('set', {name: state.openSet})).slots;
        state.pickedSlots = [];
        state.pickedPortraits = [];
        renderSlotSelection();
        renderSlotGrid();
    }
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
        // нарезка кладёт портреты рядом с листами, и её точка отката живёт там же: без адреса
        // непонятно, откуда именно откат уберёт файлы
        const where = point.where && state.mod && point.where !== state.mod.path
            ? ` · ${point.where}` : '';
        block.querySelector('.stamp').textContent =
            `${point.stamp} · ${point.files} ${t('backup.files')}${where}`;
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
/**
 * Наборы и слоты для импорта. Слот раньше вписывали руками, подглядывая в подсказку, — а имена
 * вроде pre_fun13 не запоминаются и не проверяются. Теперь сначала набор, потом слот внутри него,
 * и в обычном режиме на выбор даются только незакрытые: закрывать второй раз уже закрытое —
 * это затирать собственную работу.
 */
async function loadSlotList() {
    const data = await api('sets');
    state.sets = data.sets.filter(set => set.total > 0);
    renderSetList();
}

/**
 * Какие наборы показывать, зависит от дела. Перехватывать можно только ванильные, а дополнять —
 * то, во что мод уже писал: закрытые им слоты ванильных наборов и свои наборы целиком.
 */
function renderSetList() {
    const append = $('#import-mode-add').checked;
    const replace = $('#import-mode-replace').checked;
    const list = $('#import-set');
    const chosen = list.value;
    // в замене набор без единого свободного слота — тупик: список слотов у него пуст, и выбрать
    // в нём нечего. Такой набор не показываем вовсе, а не заставляем открывать его и убеждаться
    const shown = (state.sets || []).filter(set => append ? set.own || set.covered > 0
        : !set.own && (!replace || set.covered < set.total));
    // сверху то, с чем работают дальше: свои наборы, потом наиболее закрытые — а в замене,
    // наоборот, те, где ванили осталось больше
    shown.sort((a, b) => (append ? (b.own ? 1 : 0) - (a.own ? 1 : 0) || b.covered - a.covered
        : (b.total - b.covered) - (a.total - a.covered)) || a.name.localeCompare(b.name));
    list.innerHTML = '';
    shown.forEach(set => {
        const option = document.createElement('option');
        option.value = set.name;
        option.textContent = set.own
            ? `${set.name} · ${t('import.ownSet')} · ${set.total}`
            : append
                ? `${set.name} · ${set.covered} ${t('import.coveredOf')} ${set.total}`
                : `${set.name} · ${set.total - set.covered} ${t('import.freeOf')} ${set.total}`;
        list.append(option);
    });
    if (chosen && shown.some(set => set.name === chosen)) {
        list.value = chosen;                             // выбор пережил обновление списка
    }
    renderImportSlots();
}

/**
 * Слоты выбранного набора: в режиме замены — только свободные, в дополнении — наоборот, только
 * закрытые модом. И там же сказано, что даст дополнение: обмануть ожидание тут проще всего.
 */
function renderImportSlots() {
    const set = (state.sets || []).find(entry => entry.name === $('#import-set').value);
    const named = $('#import-mode-named').checked;
    const append = $('#import-mode-add').checked;
    const list = $('#import-slot');
    const note = $('#import-slot-note');
    const chosen = list.value;
    list.innerHTML = '';
    if (!set) {
        // пустой список сам по себе ничего не объясняет: говорим, чего не хватает. Наборов может
        // не быть и по хорошей причине — мод закрыл всю ваниль; тогда сюда идти уже незачем
        const nothingLeft = state.mod && !$('#import-set').options.length;
        note.textContent = !state.mod ? t('import.pickModFirst')
            : nothingLeft ? t('import.everySetTaken') : '';
        note.classList.toggle('warn', !state.mod || nothingLeft);
        list.disabled = true;
        $('#import-plan').disabled = true;
        return;
    }
    if (append && set.own) {
        // свой набор дополняется целиком: выбирать слот не из чего и незачем
        list.disabled = true;
        $('#import-plan').disabled = false;
        note.textContent = t('import.appendSetNote');
        note.classList.remove('warn');
        return;
    }
    // в режиме своего имени показываем все слоты: там мододел сам знает, что переписывает
    const slots = append ? set.slots.filter(slot => slot.covered)
        : named ? set.slots : set.slots.filter(slot => !slot.covered);
    slots.forEach(slot => {
        const option = document.createElement('option');
        option.value = slot.name;
        option.textContent = slot.covered ? `${slot.name} · ${t('slot.taken')}` : slot.name;
        list.append(option);
    });
    if (chosen && slots.some(slot => slot.name === chosen)) {
        list.value = chosen;
    }
    const empty = slots.length === 0;
    list.disabled = empty;
    $('#import-plan').disabled = empty;
    note.textContent = empty ? (append ? t('import.nothingCovered') : t('import.allTaken'))
        : append ? t('import.appendSlotNote') : '';
    note.classList.toggle('warn', empty);
}

/* ---------- Wiring ---------- */

function switchTab(name) {
    document.querySelectorAll('nav button').forEach(b => b.classList.toggle('active', b.dataset.tab === name));
    document.querySelectorAll('.tab').forEach(s => s.classList.toggle('active', s.id === name));
    if (name === 'cutout') {
        refreshModel(false);                             // в селекторе нейросеть — прогреется заранее
    }
    if (name === 'import' && state.mod && !(state.sets || []).length) {
        loadSlotList();                                  // мод выбран, а списки ещё не наполнялись
    }
}

document.querySelectorAll('nav button').forEach(button =>
    button.onclick = () => switchTab(button.dataset.tab));
document.querySelectorAll('[data-close]').forEach(button =>
    button.onclick = () => $('#' + button.dataset.close).classList.add('hidden'));

LANGS.forEach(lang => {
    const option = document.createElement('option');
    option.value = lang.code;
    option.textContent = lang.name;
    $('#lang').append(option);
});
$('#lang').onchange = async event => {
    state.lang = event.target.value;
    remember('lang', state.lang);
    await loadLanguage(state.lang);
    applyLanguage();
};
$('#refresh-audit').onclick = refreshAudit;
$('#hide-done').onchange = event => {
    state.hideDone = event.target.checked;
    remember('hide-done', state.hideDone ? '1' : '0');
    if (state.audit) {
        renderCoverage();                                // перечитывать мод ради показа незачем
    }
};
$('#show-backups').onclick = showBackups;
$('#fill-selected').onclick = () => planFill(state.openSet, state.pickedSlots);
$('#clean-selected').onclick = () => cleanTargets(pickedClosed());
$('#fix-overrides').onclick = planFix;
$('#import-plan').onclick = planImport;
$('#import-mode-replace').onchange = renderImportMode;
$('#import-mode-named').onchange = renderImportMode;
$('#import-mode-new').onchange = renderImportMode;
$('#import-mode-add').onchange = renderImportMode;
$('#import-set').onchange = renderImportSlots;
renderImportMode();
$('#plan-apply').onclick = applyPlan;

$('#show-workshop').onchange = event => {
    state.showWorkshop = event.target.checked;
    remember('workshop', state.showWorkshop ? '1' : '0');
    if (state.found) {
        renderMods();
        renderCompanions();
    }
};

$('#import-from').onchange = event => showImportPreview(event.target.value.trim());
$('#import-preview').onmousedown = startRubberBand;
$('#page-prev').onclick = () => turnPage(-1);
$('#page-next').onclick = () => turnPage(1);
$('#import-clear').onclick = () => {
    state.picked = [];
    state.lastPicked = -1;
    renderPicked();
};
$('#import-main-clear').onclick = () => {
    state.main = '';                                     // снова ведёт первая картинка, как до пометки
    renderMain();
};
$('#import-browse').onclick = () => openPicker($('#import-from').value.trim(), path => {
    $('#import-from').value = path;
    remember('import-from', path);
    if (!$('#import-name').value.trim()) {
        $('#import-name').value = suggestSetName(path);
    }
    showImportPreview(path);
});
renderCutCount();                                        // сохранять пока нечего — кнопка серая
$('#cutout-run').onclick = runCutout;
$('#cutout-all').onclick = () => pickEveryCut(true);
$('#cutout-none').onclick = () => pickEveryCut(false);
$('#cutout-save').onclick = planCutout;
$('#cutout-browse').onclick = () => openPicker($('#cutout-from').value.trim(), path => {
    // папку выбрали — но разбор не начинаем: он может занять минуту, и решает это пользователь
    $('#cutout-from').value = path;
    remember('cutout-from', path);
    suggestCutTarget();
});
$('#cutout-from').onchange = () => {
    remember('cutout-from', $('#cutout-from').value.trim());
    suggestCutTarget();
};
$('#retouch-erase').onclick = () => setRetouchMode('erase');
$('#retouch-keep').onclick = () => setRetouchMode('keep');
$('#retouch-restore').onclick = () => setRetouchMode('restore');
$('#retouch-crop').onclick = () => setRetouchMode('crop');
$('#retouch-wipe').onclick = () => setRetouchMode('wipe');
// нейросеть здесь не режим, а разовое действие: она перерезает эту фигуру заново
$('#retouch-neural').onclick = () => applyRetouch('neural', 0, 0);
// а это — та же нейросеть, но поверх нынешнего состояния: сколько раз нажмут, столько и пройдёт
$('#retouch-refine').onclick = () => applyRetouch('refine', 0, 0);
// способ резки переживает перезапуск: у кого нейросеть, у того она и в следующий раз
// лист целиком возвращает всё, что потерялось при делении: разрезанного пополам персонажа, голову
$('#retouch-whole').onclick = () => applyRetouch('whole', 0, 0);
$('#retouch-split').onclick = () => splitOut('');
$('#retouch-lasso').onclick = () => setRetouchMode('lasso');
$('#retouch-lassowipe').onclick = () => setRetouchMode('lassowipe');
$('#retouch-take').onclick = () => setRetouchMode('take');
$('#cutout-engine').onchange = () => {
    remember('cutout-engine', $('#cutout-engine').value);
    refreshModel(true);
};
$('#model-download').onclick = downloadModel;
$('#retouch-undo').onclick = undoRetouch;
$('#cutout-to-browse').onclick = () => openPicker($('#cutout-to').value.trim() || defaultCutTarget(),
    path => {
        $('#cutout-to').value = path;
        keepCutTarget(path);
    });
$('#cutout-to').onchange = () => keepCutTarget($('#cutout-to').value.trim());
$('#picker-choose').onclick = () => {
    $('#picker-panel').classList.add('hidden');
    if (picker.onPick) {
        picker.onPick(picker.path);
    }
};
/** Ctrl+Z — привычный откат. В поле ввода он остаётся отменой набора, туда не лезем. */
document.addEventListener('keydown', event => {
    const typing = /^(input|textarea|select)$/i.test(event.target.tagName);
    if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'z' && !typing) {
        event.preventDefault();
        // пока правят фигуру, отмена относится к ней: откат правки мода тут был бы неожиданностью
        if (!$('#retouch-panel').classList.contains('hidden')) {
            undoRetouch();
        } else if (state.mod) {
            showBackups();
        }
    }
});

$('#scan-duplicates').onclick = () => startDuplicateScan();
$('#scan-cancel').onclick = async () => {
    await api('duplicates/cancel');
    showScanProgress(null);
};

/**
 * Прошлый выбор на своих местах: язык, отметки, папки и способ нарезки. Всё это лежит у
 * приложения, поэтому и раскладывается здесь, а не при разборе страницы — до ответа сервера
 * знать эти значения неоткуда.
 */
function applySettings() {
    state.lang = saved('lang', state.lang);
    state.showWorkshop = saved('workshop') === '1';
    state.hideDone = saved('hide-done') === '1';
    state.renumber = saved('renumber', '1') !== '0';
    try {
        state.companions = JSON.parse(saved('companions', '[]'));
    } catch (error) {
        state.companions = [];                           // список испорчен — начинаем с пустого
    }
    $('#lang').value = state.lang;
    $('#show-workshop').checked = state.showWorkshop;
    $('#hide-done').checked = state.hideDone;
    $('#import-from').value = saved('import-from');
    $('#cutout-from').value = saved('cutout-from');
    $('#cutout-to').value = saved('cutout-to');
    $('#cutout-engine').value = saved('cutout-engine', 'colour');
    suggestCutTarget();                                  // папка листов известна с прошлого раза
}

/** Английский нужен всегда как запасной, выбранный язык — поверх него. */
(async function start() {
    // настройки первыми: от них зависит и язык, и то, что покажут вкладки
    Object.assign(settings, await api('settings', {}, true).catch(() => ({})));
    applySettings();
    await loadLanguage('en');
    if (state.lang !== 'en' && !await loadLanguage(state.lang)) {
        state.lang = 'en';
        $('#lang').value = 'en';
    }
    applyLanguage();
    refreshModel(false);
    const folder = $('#import-from').value.trim();
    if (folder) {
        showImportPreview(folder).catch(() => {});       // папка могла исчезнуть с прошлого запуска
    }
    loadSetup().catch(error => toast(String(error)));
})();
