# Формат словаря ZKeys

**Русский** · [English](DICTIONARY_FORMAT.md)

Движок подсказок читает словари из `app/src/main/assets/` в таком порядке:

1. `dict_<lang>.db` — готовая база SQLite (копируется в `filesDir/dict/dict_<lang>.db` при первом запуске).
2. `dict_<lang>.json` — JSON-словарь (импортируется в локальную SQLite при первом запуске).
3. `words_<lang>.txt` — старый простой список слов (используется как запасной вариант).

`<lang>` — код языка: `ru`, `en`, `uk`, `de`, `fr`, `es`, `tr`.

## JSON

Компактный формат (рекомендуется для больших словарей):

```json
{
  "format": "zkeys-dict",
  "version": 1,
  "lang": "ru",
  "words": [
    ["привет", 125000],
    ["мир", 98000]
  ],
  "bigrams": [
    ["привет", "мир", 1200]
  ],
  "trigrams": [
    ["я", "тебя", "люблю", 300]
  ]
}
```

Также поддерживаются объекты вместо массивов:

```json
{
  "words": [{"w": "привет", "f": 125000}],
  "bigrams": [{"w1": "привет", "w2": "мир", "f": 1200}],
  "trigrams": [{"w1": "я", "w2": "тебя", "w3": "люблю", "f": 300}]
}
```

Поля:

- `words` — слова в нижнем регистре и их частоты (целые числа).
- `bigrams` — пары `w1 → w2` и частоты.
- `trigrams` — тройки `w1, w2 → w3` и частоты.
- `format`/`version`/`lang` — необязательные метаданные.

## SQLite

Готовая база должна содержать таблицы:

```sql
CREATE TABLE words(
    word TEXT PRIMARY KEY,
    freq INTEGER NOT NULL DEFAULT 0,
    user_freq INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE bigrams(
    w1 TEXT NOT NULL,
    w2 TEXT NOT NULL,
    freq INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY(w1, w2)
);

CREATE TABLE trigrams(
    w1 TEXT NOT NULL,
    w2 TEXT NOT NULL,
    w3 TEXT NOT NULL,
    freq INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY(w1, w2, w3)
);

CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT);

CREATE INDEX idx_bigrams_freq ON bigrams(freq DESC);
CREATE INDEX idx_trigrams_freq ON trigrams(freq DESC);
PRAGMA user_version = 1;
```

`user_freq` — счётчик самообучения: при вводе слова или выборе подсказки он растёт.
Эффективная частота при загрузке: `freq + user_freq * 5000`.

## Генерация из датасетов и переписок

В репозитории есть скрипт `tools/build_dict.py` (только стандартная библиотека Python 3):

```bash
# слова + N-граммы из файлов
python3 tools/build_dict.py --lang ru \
  --words data/ru_words.txt \
  --bigrams data/ru_bigrams.tsv \
  --trigrams data/ru_trigrams.tsv \
  --out app/src/main/assets/dict_ru.json \
  --db app/src/main/assets/dict_ru.db

# добавить личные переписки (текст): слова и N-граммы посчитаются автоматически
python3 tools/build_dict.py --lang ru \
  --words data/ru_words.txt \
  --text data/chats/*.txt \
  --out app/src/main/assets/dict_ru.json
```

Форматы входных файлов:

- `words`: `слово<tab>частота`, `слово частота` или просто `слово` (тогда частота назначается по порядку строк).
- `bigrams`: `w1<tab>w2<tab>частота` или `w1 w2 частота`.
- `trigrams`: `w1<tab>w2<tab>w3<tab>частота` или `w1 w2 w3 частота`.
- `--text`: обычный текст; слова приводятся к нижнему регистру, считаются униграммы, биграммы и триграммы.

Полезные ограничения: `--max-words` (по умолчанию 60000), `--max-bigrams` (80000),
`--max-trigrams` (40000), `--min-word-freq`, `--min-ngram-freq`.

## Как это использует движок

- **Trie** хранит слова с весом `ln(1 + эффективная частота)` и отдаёт top-K продолжений префикса.
- **SymSpell** строит индекс удалений по 25 тыс. самых частых слов и проверяет кандидатов
  взвешенным расстоянием Дамерау–Левенштейна (замена на соседнюю клавишу дешевле).
- **N-граммы** загружаются в память (до 80 тыс. биграмм и 40 тыс. триграмм) и дают
  предсказание следующего слова.
- **Самообучение** пишет в SQLite через одну очередь в фоне: слово, биграмма и триграмма
  получают +1 к частоте; в памяти вес слова тоже увеличивается сразу.
