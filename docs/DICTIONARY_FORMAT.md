# ZKeys dictionary format

**English** · [Русский](DICTIONARY_FORMAT.ru.md)

The suggestion engine reads dictionaries from `app/src/main/assets/` in this order:

1. `dict_<lang>.db` — a ready SQLite database (copied to `filesDir/dict/dict_<lang>.db` on first launch).
2. `dict_<lang>.json` — a JSON dictionary (imported into the local SQLite on first launch).
3. `words_<lang>.txt` — the legacy plain word list (used as a fallback).

`<lang>` is the language code: `ru`, `en`, `uk`, `de`, `fr`, `es`, `tr`.

## JSON

Compact format (recommended for large dictionaries):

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

Objects instead of arrays are supported too:

```json
{
  "words": [{"w": "привет", "f": 125000}],
  "bigrams": [{"w1": "привет", "w2": "мир", "f": 1200}],
  "trigrams": [{"w1": "я", "w2": "тебя", "w3": "люблю", "f": 300}]
}
```

Fields:

- `words` — lowercase words and their frequencies (integers).
- `bigrams` — `w1 → w2` pairs and frequencies.
- `trigrams` — `w1, w2 → w3` triples and frequencies.
- `format`/`version`/`lang` — optional metadata.

## SQLite

A ready database must contain these tables:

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

`user_freq` is the self-learning counter: it grows when a word is typed or a suggestion is picked.
Effective frequency at load time: `freq + user_freq * 5000`.

## Building from datasets and chat logs

The repository ships `tools/build_dict.py` (Python 3 standard library only):

```bash
# words + N-grams from files
python3 tools/build_dict.py --lang ru \
  --words data/ru_words.txt \
  --bigrams data/ru_bigrams.tsv \
  --trigrams data/ru_trigrams.tsv \
  --out app/src/main/assets/dict_ru.json \
  --db app/src/main/assets/dict_ru.db

# add your own chats (plain text): words and N-grams are counted automatically
python3 tools/build_dict.py --lang ru \
  --words data/ru_words.txt \
  --text data/chats/*.txt \
  --out app/src/main/assets/dict_ru.json
```

Input file formats:

- `words`: `word<tab>frequency`, `word frequency` or just `word` (frequency is then assigned by line order).
- `bigrams`: `w1<tab>w2<tab>frequency` or `w1 w2 frequency`.
- `trigrams`: `w1<tab>w2<tab>w3<tab>frequency` or `w1 w2 w3 frequency`.
- `--text`: plain text; words are lowercased, unigrams, bigrams and trigrams are counted.

Useful limits: `--max-words` (default 60000), `--max-bigrams` (80000),
`--max-trigrams` (40000), `--min-word-freq`, `--min-ngram-freq`.

## How the engine uses it

- **Trie** stores words weighted by `ln(1 + effective frequency)` and returns top-K continuations of a prefix.
- **SymSpell** builds a deletion index over the 25k most frequent words and checks candidates
  with a weighted Damerau–Levenshtein distance (substituting a neighbouring key is cheaper).
- **N-grams** are loaded into memory (up to 80k bigrams and 40k trigrams) and predict the next word.
- **Self-learning** writes to SQLite through a single background queue: a word, a bigram and a trigram
  each get +1 frequency; the in-memory word weight grows immediately as well.
