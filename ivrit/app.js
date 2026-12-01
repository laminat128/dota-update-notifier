/* Логика приложения. Никаких внешних библиотек и сервера не нужно. */
(function () {
  'use strict';

  const KEY = 'ivrit-study-v1';
  const DAY = 86400000;
  const INTERVALS = [0, 1, 2, 4, 8, 16]; // интервалы в днях для box 0..5

  const $ = (sel) => document.querySelector(sel);
  const esc = (s) => String(s == null ? '' : s).replace(/[&<>"']/g, (c) => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
  }[c]));

  function fresh() {
    return {
      srs: {}, extra: {}, plan: {}, history: {}, settings: { dark: false },
      stats: { streak: 0, lastStudyDate: null, daysStudied: 0, cardsReviewed: 0, quizTaken: 0, bestScore: 0 }
    };
  }

  function load() {
    try {
      const raw = localStorage.getItem(KEY);
      if (!raw) return fresh();
      const p = JSON.parse(raw);
      const f = fresh();
      return {
        ...f, ...p,
        srs: p.srs || {}, extra: p.extra || {}, plan: p.plan || {},
        history: p.history || {}, settings: { ...f.settings, ...(p.settings || {}) },
        stats: { ...f.stats, ...(p.stats || {}) }
      };
    } catch (e) {
      return fresh();
    }
  }

  let state = load();

  function save() {
    try { localStorage.setItem(KEY, JSON.stringify(state)); } catch (e) { /* приватный режим */ }
  }

  function dkey(d) {
    return [d.getFullYear(), String(d.getMonth() + 1).padStart(2, '0'), String(d.getDate()).padStart(2, '0')].join('-');
  }

  function markStudy() {
    const today = dkey(new Date());
    if (state.stats.lastStudyDate === today) return;
    const y = new Date();
    y.setDate(y.getDate() - 1);
    // Первый день занятий = 0, дальше серия растёт только при продолжении подряд.
    state.stats.streak = state.stats.lastStudyDate === dkey(y) ? (state.stats.streak || 0) + 1 : 0;
    state.stats.lastStudyDate = today;
    state.stats.daysStudied = (state.stats.daysStudied || 0) + 1;
    save();
  }

  function noteActivity(kind) {
    const key = dkey(new Date());
    if (!state.history[key]) state.history[key] = {};
    state.history[key][kind] = (state.history[key][kind] || 0) + 1;
    markStudy();
    save();
  }

  function plural(n, one, few, many) {
    const a = n % 10, b = n % 100;
    if (a === 1 && b !== 11) return one;
    if (a >= 2 && a <= 4 && (b < 12 || b > 14)) return few;
    return many;
  }

  function streakTier(n) {
    if (n <= 0) return 'zero';
    if (n <= 2) return 'aqua';
    if (n <= 6) return 'blue';
    if (n <= 13) return 'orange';
    return 'red';
  }

  // Анимации через transform: compositor их не перерисовывает, поэтому плавнее.
  const raf = window.requestAnimationFrame
    ? window.requestAnimationFrame.bind(window)
    : (fn) => setTimeout(fn, 16);

  function setScale(el, axis, value) {
    if (!el) return;
    const v = Math.max(0, Math.min(1, value || 0));
    const key = axis === 'X' ? 'scaleX' : 'scaleY';
    if (el.dataset[key] === String(v)) return;
    el.dataset[key] = String(v);
    raf(() => { el.style.transform = key + '(' + v + ')'; });
  }

  function shuffle(arr) {
    const a = arr.slice();
    for (let i = a.length - 1; i > 0; i--) {
      const j = Math.floor(Math.random() * (i + 1));
      [a[i], a[j]] = [a[j], a[i]];
    }
    return a;
  }

  let currentAudio = null;
  let toastTimer = null;

  function showToast(message) {
    const el = $('#toast');
    if (!el) return;
    el.textContent = message;
    el.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.classList.remove('show'), 1600);
  }

  function applyTheme() {
    document.body.classList.toggle('dark', !!state.settings.dark);
    const btn = $('#themeBtn');
    if (btn) btn.textContent = state.settings.dark ? '☀️ Светлая' : '🌙 Тёмная';
  }

  function speak(text) {
    if (!text) return;
    showToast('🔊 ' + text);

    // Сначала локальный MP3 — работает даже без голосов в браузере.
    const map = typeof AUDIO_MAP !== 'undefined' ? AUDIO_MAP : null;
    const url = map ? map[text] : null;
    if (url) {
      try {
        if (currentAudio) { currentAudio.pause(); currentAudio.currentTime = 0; }
        currentAudio = new Audio(url);
        currentAudio.play().catch(() => fallbackSpeech(text));
        return;
      } catch (e) { /* пробуем синтезатор браузера */ }
    }
    fallbackSpeech(text);
  }

  function fallbackSpeech(text) {
    if (!('speechSynthesis' in window)) return;
    try {
      window.speechSynthesis.cancel();
      const u = new SpeechSynthesisUtterance(text);
      u.lang = 'he-IL';
      u.rate = 0.85;
      const voice = window.speechSynthesis.getVoices().find((v) => /he|iw/i.test(v.lang));
      if (voice) u.voice = voice;
      window.speechSynthesis.speak(u);
    } catch (e) { /* озвучка необязательна */ }
  }

  /* ---------- Карточки ---------- */

  function allCards() {
    const out = [];
    DATA.letters.forEach((l) => out.push({
      id: 'letter-' + l.ch, cat: 'Буквы', front: l.ch,
      back: l.tr + ' — ' + l.sound + (l.note ? ' · ' + l.note : ''),
      speak: l.name, sub: l.name
    }));
    DATA.finals.forEach((f) => out.push({
      id: 'final-' + f.ch, cat: 'Конечные буквы', front: f.ch,
      back: f.tr + ' — ' + f.sound + ' · ' + f.note,
      speak: (DATA.letters.find((l) => l.ch === f.from) || {}).name, sub: 'от ' + f.from
    }));
    DATA.nikud.forEach((n) => out.push({
      id: 'nikud-' + n.mark, cat: 'Огласовки', front: n.mark,
      back: n.tr + ' — ' + n.sound + '. Пример: ' + n.example,
      speak: n.example.split(' / ')[0], sub: n.name
    }));
    DATA.words.forEach((w) => out.push({
      id: 'word-' + w.he, cat: 'Слова', front: w.he,
      back: w.tr + ' — ' + w.ru, speak: w.he, sub: ''
    }));
    Object.keys(state.extra).forEach((id) => out.push(state.extra[id]));
    return out;
  }

  function isDue(card) {
    const e = state.srs[card.id];
    return !e || e.due <= Date.now();
  }

  function dueCount() {
    return allCards().filter(isDue).length;
  }

  function grade(id, remembered) {
    const e = state.srs[id] || { box: 0, due: 0, seen: 0, wrong: 0 };
    e.seen = (e.seen || 0) + 1;
    if (remembered) {
      e.box = Math.min(5, (e.box || 0) + 1);
      e.due = Date.now() + INTERVALS[e.box] * DAY;
    } else {
      e.wrong = (e.wrong || 0) + 1;
      e.box = 0;
      e.due = Date.now() + 60000;
    }
    state.srs[id] = e;
    state.stats.cardsReviewed = (state.stats.cardsReviewed || 0) + 1;
    noteActivity('cards');
  }

  let deck = { cards: [], i: 0, flipped: false, finished: false };

  function buildDeck() {
    const filter = $('#deckFilter').value;
    let cards = allCards();
    if (filter === 'due') cards = cards.filter(isDue);
    else cards = cards.filter((c) => c.cat === filter);
    deck = { cards, i: 0, flipped: false, finished: cards.length === 0 };
    renderCard();
  }

  function renderCard() {
    const stage = $('#cardStage');
    $('#cardInfo').textContent = 'Готово к повторению: ' + dueCount() + ' · Всего карточек: ' + allCards().length + '.';

    if (deck.finished || deck.i >= deck.cards.length) {
      const empty = deck.cards.length === 0;
      setScale($('#cardProgress'), 'X', 1);
      stage.innerHTML = '<div class="result"><div class="score">✓</div><h3>' +
        (empty ? 'Пока ничего не надо повторять' : 'Колода пройдена') + '</h3>' +
        '<p class="muted">' + (empty
          ? 'Все карточки уже запланированы на потом. Можно тренировать все подряд.'
          : deck.cards.length + ' карточек повторено. Следующие появятся по интервалам.') +
        '</p><div class="card-controls"><button type="button" class="btn" id="showAllBtn">Все карточки подряд</button>' +
        '<button type="button" class="btn primary" id="rebuildBtn">Обновить колоду</button></div></div>';
      $('#showAllBtn').addEventListener('click', () => { $('#deckFilter').value = 'all'; buildDeck(); });
      $('#rebuildBtn').addEventListener('click', buildDeck);
      return;
    }

    const c = deck.cards[deck.i];
    setScale($('#cardProgress'), 'X', deck.i / deck.cards.length);
    stage.innerHTML =
      '<div class="flashcard" id="fc" role="button" tabindex="0">' +
        '<div class="fc-meta">' + esc(c.cat) + ' · ' + (deck.i + 1) + ' из ' + deck.cards.length + '</div>' +
        '<div class="fc-front heb" dir="rtl">' + esc(c.front) + '</div>' +
        (deck.flipped
          ? '<div class="fc-back">' + esc(c.back) + '</div>'
          : '<div class="fc-hint">нажми на карточку, чтобы увидеть ответ</div>') +
        (c.sub ? '<div class="fc-hint">' + esc(c.sub) + '</div>' : '') +
      '</div>' +
      '<div class="card-controls">' +
        '<button type="button" class="btn small" id="speakCard">🔊 Послушать</button>' +
        '<button type="button" class="btn bad" id="noBtn"' + (deck.flipped ? '' : ' disabled') + '>Не помню</button>' +
        '<button type="button" class="btn good" id="yesBtn"' + (deck.flipped ? '' : ' disabled') + '>Помню</button>' +
      '</div>';

    const flip = () => { deck.flipped = true; renderCard(); };
    $('#fc').addEventListener('click', flip);
    $('#fc').addEventListener('keydown', (e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); flip(); } });
    $('#speakCard').addEventListener('click', () => speak(c.speak));
    $('#noBtn').addEventListener('click', () => answerCard(false));
    $('#yesBtn').addEventListener('click', () => answerCard(true));
  }

  function answerCard(remembered) {
    grade(deck.cards[deck.i].id, remembered);
    deck.i++;
    deck.flipped = false;
    renderCard();
    renderStats();
  }

  /* ---------- Тест ---------- */

  let quiz = { qs: [], i: 0, chosen: null, correct: 0, answered: false, finished: false, wrongList: [] };

  function startQuiz() {
    quiz = { qs: shuffle(DATA.quiz).slice(0, 10), i: 0, chosen: null, correct: 0, answered: false, finished: false, wrongList: [] };
    renderQuiz();
  }

  function renderQuiz() {
    const stage = $('#quizStage');

    if (quiz.finished) {
      const errors = quiz.wrongList.length
        ? '<div class="mistakes"><b>Над этим стоит поработать:</b><ul>' +
          quiz.wrongList.map((q) => '<li>' + esc(q.q) + ' → ' + esc(q.options[q.answer]) + '</li>').join('') +
          '</ul><p class="muted">Эти вопросы добавлены в карточки («Ошибки из теста»).</p></div>'
        : '<p class="muted">Ошибок нет — отличный результат!</p>';
      stage.innerHTML = '<div class="result"><div class="score">' + quiz.correct + ' / ' + quiz.qs.length + '</div>' +
        '<h3>' + (quiz.correct >= 9 ? 'Блестяще!' : quiz.correct >= 7 ? 'Хорошо!' : 'Есть куда расти — это нормально :)') + '</h3>' +
        '<p class="muted">Лучший результат: ' + (state.stats.bestScore || 0) + ' из 10</p>' + errors +
        '<div class="card-controls"><button type="button" class="btn primary" id="againBtn">Пройти ещё раз</button>' +
        '<button type="button" class="btn" id="toCardsBtn">Учить ошибки в карточках</button></div></div>';
      $('#againBtn').addEventListener('click', startQuiz);
      $('#toCardsBtn').addEventListener('click', () => {
        $('#deckFilter').value = 'Ошибки из теста';
        showTab('cards');
        buildDeck();
      });
      return;
    }

    const q = quiz.qs[quiz.i];
    const options = q.options.map((o, i) => {
      let cls = '';
      if (quiz.answered) {
        if (i === q.answer) cls = 'correct';
        else if (i === quiz.chosen) cls = 'wrong';
      }
      return '<button type="button" class="option ' + cls + '" data-i="' + i + '"' + (quiz.answered ? ' disabled' : '') + '>' +
        String.fromCharCode(65 + i) + '. ' + esc(o) + '</button>';
    }).join('');

    const feedback = quiz.answered
      ? '<div class="feedback ' + (quiz.chosen === q.answer ? '' : 'bad') + '"><b>' +
        (quiz.chosen === q.answer ? 'Верно!' : 'Неверно.') + '</b> ' + esc(q.why) + '</div>' +
        '<div class="card-controls"><button type="button" class="btn primary" id="quizNext">' +
        (quiz.i + 1 === quiz.qs.length ? 'Показать результат' : 'Следующий вопрос') + '</button></div>'
      : '';

    stage.innerHTML = '<div class="quiz-count">Вопрос ' + (quiz.i + 1) + ' из ' + quiz.qs.length + '</div>' +
      '<div class="quiz-q">' + esc(q.q) + '</div><div class="options">' + options + '</div>' + feedback;

    if (!quiz.answered) {
      stage.querySelectorAll('.option').forEach((b) => {
        b.addEventListener('click', () => answerQuestion(Number(b.dataset.i)));
      });
    } else {
      $('#quizNext').addEventListener('click', nextQuestion);
    }
  }

  function answerQuestion(i) {
    if (quiz.answered) return;
    const q = quiz.qs[quiz.i];
    quiz.chosen = i;
    quiz.answered = true;

    if (i === q.answer) {
      quiz.correct++;
    } else {
      quiz.wrongList.push(q);
      const id = 'quiz-' + DATA.quiz.indexOf(q);
      state.extra[id] = {
        id: id, cat: 'Ошибки из теста', front: q.q,
        back: 'Правильно: ' + q.options[q.answer] + '. ' + q.why,
        speak: null, sub: 'вопрос из теста'
      };
      state.srs[id] = { box: 0, due: Date.now() + 60000, seen: 0, wrong: 1 };
    }
    state.stats.quizTaken = (state.stats.quizTaken || 0) + 1;
    noteActivity('quiz');
    renderQuiz();
  }

  function nextQuestion() {
    if (quiz.i + 1 >= quiz.qs.length) {
      quiz.finished = true;
      state.stats.bestScore = Math.max(state.stats.bestScore || 0, quiz.correct);
      save();
    } else {
      quiz.i++;
      quiz.answered = false;
      quiz.chosen = null;
    }
    renderQuiz();
    renderStats();
  }

  /* ---------- Чтение ---------- */

  let reading = { pool: [], item: null, revealed: false, pos: 0 };

  function readPool(cat) {
    const syl = DATA.syllables.map((x) => ({ he: x.he, tr: x.tr, ru: x.group }));
    const words = DATA.words.map((x) => ({ he: x.he, tr: x.tr, ru: x.ru }));
    if (cat === 'syllables') return syl;
    if (cat === 'words') return words;
    if (cat === 'dialogue') return DATA.dialogue.map((x) => ({ he: x.he, tr: '', ru: x.ru }));
    return syl.concat(words);
  }

  function nextRead() {
    const cat = $('#readCat').value;
    reading.pool = readPool(cat);
    if (cat === 'dialogue') {
      reading.item = reading.pool[reading.pos % reading.pool.length];
      reading.pos++;
    } else {
      reading.item = reading.pool[Math.floor(Math.random() * reading.pool.length)];
    }
    reading.revealed = false;
    renderRead();
  }

  function renderRead() {
    const it = reading.item;
    if (!it) return;
    $('#readStage').innerHTML =
      '<div class="read-item heb" dir="rtl">' + esc(it.he) + '</div>' +
      '<div class="card-controls">' +
        '<button type="button" class="btn small" id="speakRead">🔊 Послушать</button>' +
        '<button type="button" class="btn" id="revealBtn">' + (reading.revealed ? 'Ответ открыт' : 'Показать ответ') + '</button>' +
        '<button type="button" class="btn primary" id="nextReadBtn">Следующее →</button>' +
      '</div>' +
      '<div class="read-answer">' + (reading.revealed
        ? esc(it.tr) + '<span class="ru">' + esc(it.ru) + '</span>'
        : '<span class="ru">Прочитай вслух, затем проверь себя</span>') + '</div>';
    $('#speakRead').addEventListener('click', () => speak(it.he));
    $('#revealBtn').addEventListener('click', () => { reading.revealed = true; noteActivity('read'); renderRead(); });
    $('#nextReadBtn').addEventListener('click', nextRead);
  }

  /* ---------- Алфавит ---------- */

  let selectedLetter = 0;

  function renderAlphabet() {
    const rows = DATA.letters.map((l, i) =>
      '<tr data-i="' + i + '"' + (i === selectedLetter ? ' class="selected"' : '') + '>' +
        '<td class="letter-cell heb" dir="rtl">' + esc(l.ch) + '</td>' +
        '<td class="heb" dir="rtl">' + esc(l.name) + '</td>' +
        '<td>' + esc(l.tr) + '</td><td>' + esc(l.sound) + '</td>' +
        '<td><button type="button" class="speak" data-speak="' + esc(l.name) + '" title="Послушать">🔊</button></td>' +
      '</tr>').join('');

    $('#alphabetStage').innerHTML =
      '<div class="table-wrap"><table><thead><tr><th>Буква</th><th>Название</th><th>Транслитерация</th><th>Звук</th><th></th></tr></thead>' +
      '<tbody>' + rows + '</tbody></table></div><div class="detail" id="letterDetail"></div>';
    $('#alphabetStage').querySelectorAll('tr[data-i]').forEach((tr) => {
      tr.addEventListener('click', () => { selectedLetter = Number(tr.dataset.i); renderAlphabet(); });
    });
    renderLetterDetail();

    $('#finalsStage').innerHTML = '<div class="table-wrap"><table><thead><tr><th>Конечная</th><th>Обычная</th><th>Читается</th><th>Заметка</th><th></th></tr></thead><tbody>' +
      DATA.finals.map((f) => '<tr><td class="letter-cell heb" dir="rtl">' + esc(f.ch) + '</td>' +
        '<td class="letter-cell heb" dir="rtl">' + esc(f.from) + '</td><td>' + esc(f.sound) + '</td><td>' + esc(f.note) + '</td>' +
        '<td><button type="button" class="speak" data-speak="' + esc((DATA.letters.find((l) => l.ch === f.from) || {}).name) + '" title="Послушать">🔊</button></td></tr>').join('') +
      '</tbody></table></div>';

    $('#nikudStage').innerHTML = '<div class="table-wrap"><table><thead><tr><th>Знак</th><th>Название</th><th>Звук</th><th>Пример</th><th></th></tr></thead><tbody>' +
      DATA.nikud.map((n) => '<tr><td class="mark-cell heb" dir="rtl">' + esc(n.mark) + '</td>' +
        '<td class="heb" dir="rtl">' + esc(n.name) + '</td><td>' + esc(n.tr) + ' — ' + esc(n.sound) + '</td>' +
        '<td class="heb" dir="rtl">' + esc(n.example) + '</td>' +
        '<td><button type="button" class="speak" data-speak="' + esc(n.example.split(' / ')[0]) + '" title="Послушать">🔊</button></td></tr>').join('') +
      '</tbody></table></div>';
  }

  function renderLetterDetail() {
    const l = DATA.letters[selectedLetter];
    const example = DATA.words.find((w) => w.he.charAt(0) === l.ch);
    $('#letterDetail').innerHTML =
      '<div class="row wrap" style="align-items:flex-start">' +
        '<div class="big heb" dir="rtl">' + esc(l.ch) + '</div>' +
        '<div><b class="heb" dir="rtl">' + esc(l.name) + '</b> · ' + esc(l.tr) +
        '<p style="margin:6px 0 0">Звук: ' + esc(l.sound) + (l.note ? '. ' + esc(l.note) : '') + '</p>' +
        (example ? '<p class="muted" style="margin:6px 0 0">Пример: <span class="heb" dir="rtl">' + esc(example.he) +
          '</span> — ' + esc(example.ru) + '</p>' : '') +
        '<button type="button" class="btn small" data-speak="' + esc(l.name) + '" style="margin-top:8px">🔊 Послушать</button>' +
        '</div></div>';
  }

  /* ---------- План ---------- */

  function renderPlan() {
    const done = DATA.plan.filter((p) => state.plan[p.day]).length;
    setScale($('#planProgress'), 'X', done / DATA.plan.length);
    $('#planStage').innerHTML = DATA.plan.map((p) =>
      '<label class="plan-item' + (state.plan[p.day] ? ' done' : '') + '">' +
        '<input type="checkbox" data-day="' + p.day + '"' + (state.plan[p.day] ? ' checked' : '') + '>' +
        '<span><b>День ' + p.day + ' · <span class="heb" dir="rtl">' + esc(p.letters) + '</span></b>' +
        '<span>' + esc(p.task) + '</span></span></label>').join('');
    $('#planStage').querySelectorAll('input').forEach((box) => {
      box.addEventListener('change', () => {
        state.plan[box.dataset.day] = box.checked;
        noteActivity('plan');
        renderPlan();
      });
    });
  }

  /* ---------- Практика ---------- */

  let practice = { mode: 'build', item: null, tiles: [], answer: [], options: [], checked: null, correctCount: 0, totalCount: 0 };

  function graphemes(text) {
    if (window.Intl && Intl.Segmenter) {
      return Array.from(new Intl.Segmenter('he', { granularity: 'grapheme' }).segment(text), (s) => s.segment);
    }
    return Array.from(text);
  }

  function nextPractice() {
    const w = DATA.words[Math.floor(Math.random() * DATA.words.length)];
    practice.item = w;
    practice.checked = null;
    if (practice.mode === 'build') {
      practice.tiles = shuffle(graphemes(w.he));
      practice.answer = [];
    } else {
      const other = shuffle(DATA.words.filter((x) => x.ru !== w.ru)).slice(0, 3).map((x) => x.ru);
      practice.options = shuffle([w.ru].concat(other));
    }
    renderPractice();
  }

  function renderPractice() {
    const it = practice.item;
    if (!it) return;
    $('#practiceScore').textContent = 'Правильно: ' + practice.correctCount + ' из ' + practice.totalCount;
    const stage = $('#practiceStage');
    const feedback = practice.checked === null ? '' :
      (practice.checked
        ? 'Верно! <span class="heb" dir="rtl">' + esc(it.he) + '</span> — ' + esc(it.ru)
        : 'Не совсем. Правильно: <span class="heb" dir="rtl">' + esc(it.he) + '</span> — ' + esc(it.ru));
    const feedbackClass = practice.checked === null ? '' : (practice.checked ? ' ok' : ' no');

    if (practice.mode === 'build') {
      const tiles = practice.tiles.map((t, i) =>
        '<button type="button" class="tile' + (practice.answer.indexOf(i) >= 0 ? ' used' : '') +
        '" data-i="' + i + '"' + (practice.checked !== null ? ' disabled' : '') + '>' + esc(t) + '</button>').join('');
      const answer = practice.answer.map((i) =>
        '<button type="button" class="tile" data-ans="' + i + '"' + (practice.checked !== null ? ' disabled' : '') + '>' +
        esc(practice.tiles[i]) + '</button>').join('');
      stage.innerHTML =
        '<div class="practice-prompt">Собери слово: <b>' + esc(it.ru) + '</b></div>' +
        '<div class="practice-hint">Выбирай буквы в нужном порядке. Нажатие на букву в ответе — убрать её.</div>' +
        '<div class="answer-row" id="answerRow">' + (answer || '<span class="muted">здесь появится слово</span>') + '</div>' +
        '<div class="tile-row" id="tileRow">' + tiles + '</div>' +
        '<div class="card-controls">' +
          '<button type="button" class="btn small" id="speakPractice">🔊 Послушать</button>' +
          '<button type="button" class="btn primary" id="checkBuild">Проверить</button>' +
          '<button type="button" class="btn" id="nextPractice">Дальше →</button>' +
        '</div>' +
        '<div class="practice-feedback' + feedbackClass + '">' + feedback + '</div>';

      stage.querySelectorAll('[data-i]').forEach((b) => b.addEventListener('click', () => {
        const i = Number(b.dataset.i);
        if (practice.answer.indexOf(i) < 0) practice.answer.push(i);
        renderPractice();
      }));
      stage.querySelectorAll('[data-ans]').forEach((b) => b.addEventListener('click', () => {
        practice.answer.splice(practice.answer.indexOf(Number(b.dataset.ans)), 1);
        renderPractice();
      }));
      $('#speakPractice').addEventListener('click', () => speak(it.he));
      $('#checkBuild').addEventListener('click', () => {
        if (practice.checked !== null) return;
        const built = practice.answer.map((i) => practice.tiles[i]).join('');
        practice.checked = built === it.he;
        practice.totalCount++;
        if (practice.checked) practice.correctCount++;
        noteActivity('practice');
        renderPractice();
        renderStats();
      });
      $('#nextPractice').addEventListener('click', nextPractice);
    } else {
      const options = practice.options.map((o) => {
        let cls = '';
        if (practice.checked !== null) {
          if (o === it.ru) cls = 'correct';
          else cls = 'wrong';
        }
        return '<button type="button" class="option ' + cls + '" data-o="' + esc(o) + '"' +
          (practice.checked !== null ? ' disabled' : '') + '>' + esc(o) + '</button>';
      }).join('');
      stage.innerHTML =
        '<div class="practice-prompt">Что это значит?</div>' +
        '<div class="read-item heb" dir="rtl" style="font-size:56px;padding:22px">' + esc(it.he) + '</div>' +
        '<div class="options">' + options + '</div>' +
        '<div class="card-controls">' +
          '<button type="button" class="btn small" id="speakPractice">🔊 Послушать</button>' +
          '<button type="button" class="btn primary" id="nextPractice">Дальше →</button>' +
        '</div>' +
        '<div class="practice-feedback' + feedbackClass + '">' + feedback + '</div>';
      $('#speakPractice').addEventListener('click', () => speak(it.he));
      stage.querySelectorAll('[data-o]').forEach((b) => b.addEventListener('click', () => {
        if (practice.checked !== null) return;
        practice.checked = b.dataset.o === it.ru;
        practice.totalCount++;
        if (practice.checked) practice.correctCount++;
        noteActivity('practice');
        renderPractice();
        renderStats();
      }));
      $('#nextPractice').addEventListener('click', nextPractice);
    }
  }

  function setPracticeMode(mode) {
    practice.mode = mode;
    document.querySelectorAll('#practiceModes button').forEach((b) => {
      b.classList.toggle('active', b.dataset.mode === mode);
    });
    nextPractice();
  }

  /* ---------- Обзор и навигация ---------- */

  function renderChart() {
    const names = ['вс', 'пн', 'вт', 'ср', 'чт', 'пт', 'сб'];
    const cols = [];
    const scales = [];
    let total = 0;
    for (let i = 6; i >= 0; i--) {
      const d = new Date();
      d.setDate(d.getDate() - i);
      const rec = state.history[dkey(d)] || {};
      const count = Object.keys(rec).reduce((sum, k) => sum + (rec[k] || 0), 0);
      total += count;
      scales.push(count === 0 ? 0.03 : Math.max(0.12, Math.min(1, (12 + count * 14) / 100)));
      cols.push('<div class="chart-col">' +
        '<span class="chart-count">' + (count || '') + '</span>' +
        '<div class="chart-bar' + (count ? '' : ' empty') + '"></div>' +
        '<span class="chart-label">' + names[d.getDay()] + '</span></div>');
    }
    const wrap = $('#activityChart');
    wrap.innerHTML = cols.join('');
    wrap.querySelectorAll('.chart-bar').forEach((bar, i) => setScale(bar, 'Y', scales[i]));
    $('#weekTotal').textContent = total + ' ' + plural(total, 'действие', 'действия', 'действий');
  }

  function renderStats() {
    const learned = DATA.letters.filter((l) => ((state.srs['letter-' + l.ch] || {}).box || 0) >= 1).length;
    const st = state.stats;
    const streak = st.streak || 0;
    const badge = $('#streakBadge');
    badge.className = 'streak streak-' + streakTier(streak);
    badge.innerHTML = '<span class="streak-fire">🔥</span> ' + streak + ' ' + plural(streak, 'день', 'дня', 'дней');
    $('#stats').innerHTML =
      '<div class="stat"><b>' + learned + ' / 22</b><span>букв в работе</span></div>' +
      '<div class="stat"><b>' + dueCount() + '</b><span>карточек на сегодня</span></div>' +
      '<div class="stat"><b>' + (st.cardsReviewed || 0) + '</b><span>карточек просмотрено</span></div>' +
      '<div class="stat"><b>' + (st.bestScore || 0) + ' / 10</b><span>лучший результат теста</span></div>';
    renderChart();
  }

  function showTab(name) {
    document.querySelectorAll('.tab').forEach((b) => b.classList.toggle('active', b.dataset.tab === name));
    document.querySelectorAll('.panel').forEach((p) => p.classList.toggle('active', p.id === 'panel-' + name));
    if (name === 'home') renderStats();
    if (name === 'cards') renderCard();
    if (name === 'practice') { if (!practice.item) nextPractice(); else renderPractice(); }
    if (name === 'alphabet') renderAlphabet();
    if (name === 'plan') renderPlan();
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  /* ---------- Инициализация ---------- */

  document.querySelectorAll('.tab').forEach((b) => b.addEventListener('click', () => showTab(b.dataset.tab)));
  document.querySelectorAll('[data-go]').forEach((b) => b.addEventListener('click', () => showTab(b.dataset.go)));

  $('#resetBtn').addEventListener('click', () => {
    if (!confirm('Сбросить весь прогресс: карточки, тесты и план?')) return;
    try { localStorage.removeItem(KEY); } catch (e) { /* ignore */ }
    state = fresh();
    location.reload();
  });

  $('#deckFilter').addEventListener('change', buildDeck);
  $('#startQuizBtn').addEventListener('click', startQuiz);
  $('#readCat').addEventListener('change', () => { reading.pos = 0; nextRead(); });
  $('#themeBtn').addEventListener('click', () => {
    state.settings.dark = !state.settings.dark;
    save();
    applyTheme();
  });
  document.querySelectorAll('#practiceModes button').forEach((b) => {
    b.addEventListener('click', () => setPracticeMode(b.dataset.mode));
  });
  document.addEventListener('click', (e) => {
    const target = e.target instanceof Element ? e.target : null;
    const b = target ? target.closest('[data-speak]') : null;
    if (b) { speak(b.dataset.speak); e.stopPropagation(); }
  });

  applyTheme();
  renderStats();
  buildDeck();
  nextRead();
  nextPractice();
  renderAlphabet();
  renderPlan();
})();
