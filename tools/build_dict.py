#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Генератор словаря ZKeys из открытых датасетов и личных переписок.

Примеры:
  # только слова (частоты по порядку строк, если второй колонки нет)
  python3 tools/build_dict.py --lang ru --words words_ru.txt --out app/src/main/assets/dict_ru.json

  # слова + биграммы + триграммы + текст переписок, сразу JSON и SQLite
  python3 tools/build_dict.py --lang ru \
      --words data/ru_words.txt \
      --bigrams data/ru_bigrams.tsv \
      --trigrams data/ru_trigrams.tsv \
      --text data/chats/*.txt \
      --out app/src/main/assets/dict_ru.json \
      --db app/src/main/assets/dict_ru.db

Форматы входных файлов:
  words:    "слово<tab>частота" или "слово частота" или просто "слово" (по строке)
  bigrams:  "w1<tab>w2<tab>частота" или "w1 w2 частота"
  trigrams: "w1<tab>w2<tab>w3<tab>частота" или "w1 w2 w3 частота"
  --text:   обычный текст (переписки, книги); слова и N-граммы считаются автоматически.

Зависимости: только стандартная библиотека Python 3.
"""
import argparse
import json
import os
import re
import sqlite3
import sys
from collections import Counter

WORD_RE = re.compile(r"[A-Za-zА-Яа-яЁёІіЇїЄєҐґ']+")
SPLIT_RE = re.compile(r"[\t ]+")


def normalize(raw: str) -> str:
    s = raw.strip().lower()
    if not s:
        return ""
    out = []
    for ch in s:
        if ch.isalpha() or ch in ("'", "-"):
            out.append(ch)
    return "".join(out)


def read_words(path: str) -> Counter:
    entries = []
    explicit = False
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            parts = SPLIT_RE.split(line)
            w = normalize(parts[0])
            if not w:
                continue
            freq = 1
            if len(parts) > 1:
                try:
                    freq = max(1, int(float(parts[1])))
                    explicit = True
                except ValueError:
                    freq = 1
            entries.append((w, freq))
    if not explicit and entries:
        n = len(entries)
        entries = [(w, max(1, (n - i) * 10)) for i, (w, _) in enumerate(entries)]
    c = Counter()
    for w, f in entries:
        c[w] += f
    return c


def read_bigrams(path: str) -> Counter:
    c = Counter()
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            parts = SPLIT_RE.split(line)
            if len(parts) < 2:
                continue
            w1, w2 = normalize(parts[0]), normalize(parts[1])
            if not w1 or not w2:
                continue
            freq = 1
            if len(parts) > 2:
                try:
                    freq = max(1, int(float(parts[2])))
                except ValueError:
                    freq = 1
            c[(w1, w2)] += freq
    return c


def read_trigrams(path: str) -> Counter:
    c = Counter()
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            parts = SPLIT_RE.split(line)
            if len(parts) < 3:
                continue
            w1, w2, w3 = normalize(parts[0]), normalize(parts[1]), normalize(parts[2])
            if not w1 or not w2 or not w3:
                continue
            freq = 1
            if len(parts) > 3:
                try:
                    freq = max(1, int(float(parts[3])))
                except ValueError:
                    freq = 1
            c[(w1, w2, w3)] += freq
    return c


def read_texts(paths):
    words, bigrams, trigrams = Counter(), Counter(), Counter()
    for path in paths:
        try:
            with open(path, encoding="utf-8", errors="ignore") as f:
                text = f.read().lower()
        except OSError as e:
            print(f"Не удалось прочитать {path}: {e}", file=sys.stderr)
            continue
        tokens = [normalize(t) for t in WORD_RE.findall(text)]
        tokens = [t for t in tokens if t]
        for t in tokens:
            words[t] += 1
        for i in range(len(tokens) - 1):
            bigrams[(tokens[i], tokens[i + 1])] += 1
        for i in range(len(tokens) - 2):
            trigrams[(tokens[i], tokens[i + 1], tokens[i + 2])] += 1
    return words, bigrams, trigrams


def write_json(path, lang, words, bigrams, trigrams):
    os.makedirs(os.path.dirname(os.path.abspath(path)), exist_ok=True)
    data = {
        "format": "zkeys-dict",
        "version": 1,
        "lang": lang,
        "words": [[w, int(f)] for w, f in words],
        "bigrams": [[a, b, int(f)] for (a, b), f in bigrams],
        "trigrams": [[a, b, c, int(f)] for (a, b, c), f in trigrams],
    }
    with open(path, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, separators=(",", ":"))


def write_sqlite(path, words, bigrams, trigrams):
    os.makedirs(os.path.dirname(os.path.abspath(path)), exist_ok=True)
    if os.path.exists(path):
        os.remove(path)
    conn = sqlite3.connect(path)
    try:
        conn.executescript(
            """
            PRAGMA user_version = 1;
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
            """
        )
        conn.executemany(
            "INSERT OR REPLACE INTO words(word, freq, user_freq) VALUES(?, ?, 0)",
            [(w, int(f)) for w, f in words],
        )
        conn.executemany(
            "INSERT OR REPLACE INTO bigrams(w1, w2, freq) VALUES(?, ?, ?)",
            [(a, b, int(f)) for (a, b), f in bigrams],
        )
        conn.executemany(
            "INSERT OR REPLACE INTO trigrams(w1, w2, w3, freq) VALUES(?, ?, ?, ?)",
            [(a, b, c, int(f)) for (a, b, c), f in trigrams],
        )
        conn.execute("INSERT OR REPLACE INTO meta(key, value) VALUES('format', 'zkeys-dict')")
        conn.commit()
    finally:
        conn.close()


def main():
    ap = argparse.ArgumentParser(description="Сборка словаря ZKeys (JSON и/или SQLite)")
    ap.add_argument("--lang", required=True, help="код языка: ru, en, uk, de, fr, es, tr ...")
    ap.add_argument("--words", help="файл слов с частотами")
    ap.add_argument("--bigrams", help="файл биграмм")
    ap.add_argument("--trigrams", help="файл триграмм")
    ap.add_argument("--text", nargs="*", default=[], help="текстовые файлы (переписки) для подсчёта N-грамм")
    ap.add_argument("--out", help="куда сохранить JSON (например, app/src/main/assets/dict_ru.json)")
    ap.add_argument("--db", help="куда сохранить SQLite (например, app/src/main/assets/dict_ru.db)")
    ap.add_argument("--max-words", type=int, default=60000)
    ap.add_argument("--max-bigrams", type=int, default=80000)
    ap.add_argument("--max-trigrams", type=int, default=40000)
    ap.add_argument("--min-word-freq", type=int, default=1)
    ap.add_argument("--min-ngram-freq", type=int, default=2)
    args = ap.parse_args()

    words = Counter()
    bigrams = Counter()
    trigrams = Counter()

    if args.words:
        words.update(read_words(args.words))
    if args.bigrams:
        bigrams.update(read_bigrams(args.bigrams))
    if args.trigrams:
        trigrams.update(read_trigrams(args.trigrams))
    if args.text:
        tw, tb, tt = read_texts(args.text)
        words.update(tw)
        bigrams.update(tb)
        trigrams.update(tt)

    words = Counter({w: f for w, f in words.items() if len(w) >= 1 and f >= args.min_word_freq})
    bigrams = Counter({k: f for k, f in bigrams.items() if f >= args.min_ngram_freq})
    trigrams = Counter({k: f for k, f in trigrams.items() if f >= args.min_ngram_freq})

    word_list = words.most_common(args.max_words)
    bigram_list = bigrams.most_common(args.max_bigrams)
    trigram_list = trigrams.most_common(args.max_trigrams)

    if args.out:
        write_json(args.out, args.lang, word_list, bigram_list, trigram_list)
        print(f"JSON: {args.out} — слов {len(word_list)}, биграмм {len(bigram_list)}, триграмм {len(trigram_list)}")
    if args.db:
        write_sqlite(args.db, word_list, bigram_list, trigram_list)
        print(f"SQLite: {args.db} — слов {len(word_list)}, биграмм {len(bigram_list)}, триграмм {len(trigram_list)}")
    if not args.out and not args.db:
        print("Укажите --out и/или --db", file=sys.stderr)
        sys.exit(1)


if __name__ == "__main__":
    main()
