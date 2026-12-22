import gzip
import hashlib
import json
import sqlite3
import subprocess
import sys
import tempfile
import unittest
from contextlib import closing
from pathlib import Path

from build_dict import build as build_wikdict
from build_kaikki import build as build_kaikki
from check_dict import check_dict
from pack_dicts import pack


TOOLS = Path(__file__).resolve().parent


class DictTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.directory = Path(temp.name)

    def jsonl(self, name, entries):
        path = self.directory / name
        with gzip.open(path, "wt", encoding="utf-8") as file:
            for entry in entries:
                file.write(json.dumps(entry, ensure_ascii=False) + "\n")
        return path

    def test_wikdict(self):
        source = self.directory / "en-ru.sqlite3"
        output = self.directory / "dict.tsv"
        with closing(sqlite3.connect(source)) as db:
            db.executescript("""
                CREATE TABLE translation (
                    lexentry TEXT, sense_num INTEGER, sense TEXT, written_rep TEXT,
                    trans_list TEXT, score REAL, importance REAL
                );
                CREATE TABLE simple_translation (
                    written_rep TEXT, trans_list TEXT, max_score REAL, rel_importance REAL
                );
            """)
            db.executemany("INSERT INTO translation VALUES (?, ?, ?, ?, ?, ?, ?)", [
                ("word__noun__1", 1, "first\tgloss", "Word", "сло́во | [[речь|речь]]", 9, 2),
                ("word__noun__1", 1, "first\tgloss", "Word", "слово | выражение", 8, 2),
                ("word__verb__1", 1, "second", "Word", "выражать", 7, 2),
                ("word__noun__1", 2, "other", "Word", "термин", 6, 2),
                ("item__noun__1", 1, "thing", "item", "предмет", 5, 2),
                ("apos__noun__1", 1, "", "A’s", "а", 4, 2),
                ("apos__noun__1", 1, "", "a's", "б", 3, 2),
                ("accent__noun__1", 1, "", "é", "е\u0300", 2, 2),
            ])
            db.executemany("INSERT INTO simple_translation VALUES (?, ?, ?, ?)", [
                ("Word", "ignored", 10, 3),
                ("alone", "один", 10, 3),
                ("empty", "  ", 1, 1),
            ])
            db.commit()
        build_wikdict(str(source), str(output))
        expected = (
            "a's\tA’s\tnoun\t\tа\n"
            "a's\ta's\tnoun\t\tб\n"
            "alone\talone\t\t\tодин\n"
            "item\titem\tnoun\tthing\tпредмет\n"
            "word\tWord\tnoun\tfirst gloss\tслово, речь, выражение\n"
            "word\tWord\tnoun\tother\tтермин\n"
            "word\tWord\tverb\tsecond\tвыражать\n"
            "é\té\tnoun\t\tе\u0300\n"
        )
        self.assertEqual(output.read_bytes(), expected.encode("utf-8"))
        self.assertFalse(output.with_name("dict.tsv.part").exists())

    def test_kaikki_merge(self):
        english = self.jsonl("en.jsonl.gz", [
            {"lang_code": "en", "word": "House", "pos": "noun", "translations": [
                {"code": "uk", "word": "[[дім|ді́м]]", "sense": "a\thome"},
                {"lang_code": "uk", "word": "дім", "sense": "a\thome"},
                {"lang_code": "uk", "word": "будѝнок", "sense": "a\thome"},
                {"lang_code": "de", "word": "Haus", "sense": "a home"},
            ]},
            {"lang_code": "en", "word": "upon", "pos": "prep", "translations": [
                {"code": "uk", "word": "поверх", "sense": "on"},
            ]},
            {"lang_code": "en", "word": "A’s", "pos": "adj", "senses": [
                {"glosses": ["a sense"], "translations": [
                    {"code": "uk", "word": "ї́ї"},
                ]},
            ]},
            {"lang_code": "fr", "word": "ignored", "pos": "noun", "translations": [
                {"code": "uk", "word": "слово"},
            ]},
        ])
        foreign = self.jsonl("uk.jsonl.gz", [
            {"lang_code": "uk", "word": "житло", "pos": "noun", "senses": [{"glosses": ["house"]}]},
            {"lang_code": "uk", "word": "містити", "pos": "verb", "senses": [{"glosses": ["house"]}]},
            {"lang_code": "uk", "word": "йтѝ", "pos": "verb", "senses": [
                {"glosses": ["to go (on foot); to walk.", "second gloss"]},
                {"glosses": ["to (quickly) run (away) fast (now)."]},
                {"glosses": ["skip"], "form_of": [{"word": "йти"}]},
                {"glosses": ["alternate"], "alt_of": [{"word": "йти"}]},
                {"glosses": ["old"], "tags": ["archaic"]},
                {"glosses": ["a very long descriptive gloss instead of a short headword"]},
            ]},
            {"lang_code": "uk", "word": "літера", "pos": "character", "senses": [{"glosses": ["letter"]}]},
            {"lang_code": "de", "word": "Hund", "pos": "noun", "senses": [{"glosses": ["dog"]}]},
        ])
        output = self.directory / "uk.tsv"
        build_kaikki(english, foreign, "uk", output)
        fields = [line.split("\t") for line in output.read_text(encoding="utf-8").splitlines()]
        keys = [row[0].encode("utf-8") for row in fields]
        self.assertEqual(keys, sorted(keys))
        self.assertEqual([row for row in fields if row[0] == "house"],
                         [["house", "House", "noun", "a home", "дім, будинок"]])
        self.assertIn(["a's", "A’s", "adjective", "a sense", "її"], fields)
        self.assertIn(["go", "go", "verb", "to go (on foot); to walk.", "йти"], fields)
        self.assertIn(["run fast", "run fast", "verb", "to (quickly) run (away) fast (now).", "йти"], fields)
        self.assertIn(["walk", "walk", "verb", "to go (on foot); to walk.", "йти"], fields)
        self.assertFalse({"second gloss", "skip", "alternate", "old", "letter", "dog", "ignored"}
                         .intersection(row[0] for row in fields))
        upon = [row for row in fields if row[0] == "upon"]
        self.assertEqual(upon[0][2:], ["preposition", "on; immediately after", "на, після, відразу після"])
        self.assertEqual(upon[1][2:], ["preposition", "on", "поверх"])
        self.assertIn("shall", [row[0] for row in fields])
        self.assertFalse(output.with_name("uk.tsv.part").exists())

    def test_kaikki_other_language(self):
        english = self.jsonl("en.jsonl.gz", [
            {"lang_code": "en", "word": "zebra", "pos": "noun", "translations": [
                {"code": "fr", "word": "zèbre", "sense": "animal"},
                {"code": "fr", "word": "çà\u0301", "sense": "other"},
            ]},
            {"lang_code": "en", "word": "Éclair", "pos": "noun", "translations": [
                {"code": "fr", "word": "éclair\u0300"},
            ]},
        ])
        foreign = self.jsonl("fr.jsonl.gz", [
            {"lang_code": "fr", "word": "Müller", "pos": "noun", "senses": [{"glosses": ["miller"]}]},
        ])
        output = self.directory / "fr.tsv"
        build_kaikki(english, foreign, "fr", output)
        self.assertEqual(output.read_text(encoding="utf-8"),
                         "miller\tmiller\tnoun\tmiller\tMüller\n"
                         "zebra\tzebra\tnoun\tanimal\tzèbre\n"
                         "zebra\tzebra\tnoun\tother\tçà\n"
                         "éclair\tÉclair\tnoun\t\téclair\n")

    def run_check(self, source, *args):
        return subprocess.run([sys.executable, str(TOOLS / "check_dict.py"), str(source), *args],
                              capture_output=True, text=True)

    def test_check_thresholds(self):
        source = self.directory / "dict.tsv"
        source.write_text("a\ta\t\t\tа\na\ta\t\t\tб\nó\tÓ\t\t\tв\n", encoding="utf-8")
        words = self.directory / "words.txt"
        words.write_text("A\na\nÓ\nmissing\n", encoding="utf-8")
        self.assertEqual(check_dict(source, 3, words, 2), (3, 2))
        result = self.run_check(source, "--min-rows", "3", "--words", str(words), "--min-found", "2")
        self.assertEqual(result.returncode, 0, result.stderr)
        for args, message in [
            (("--min-rows", "4"), "at least 4 rows"),
            (("--min-rows", "3", "--words", str(words), "--min-found", "3"), "at least 3 words"),
        ]:
            with self.subTest(args=args):
                result = self.run_check(source, *args)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn(message, result.stderr)

    def test_check_bad_format(self):
        source = self.directory / "dict.tsv"
        for content, message in [
            ("a\ta\t\tvalue\n", "expected 5 fields"),
            ("a\ta\t\t\tvalue\textra\n", "expected 5 fields"),
            ("\ta\t\t\tvalue\n", "empty key"),
            ("a\t \t\t\tvalue\n", "empty key, headword or translation"),
            ("a\ta\t\t\t \n", "empty key, headword or translation"),
            ("é\té\t\t\tvalue\nz\tz\t\t\tvalue\n", "byte order"),
        ]:
            with self.subTest(content=content):
                source.write_text(content, encoding="utf-8")
                result = self.run_check(source, "--min-rows", "1")
                self.assertNotEqual(result.returncode, 0)
                self.assertIn(message, result.stderr)

    def test_pack(self):
        source = self.directory / "input.tsv"
        data = "house\thouse\tnoun\thome\tдім\n".encode("utf-8")
        source.write_bytes(data)
        langs = {
            "uk": ("Українська", "не: ", "Kaikki"),
            "de": ("Deutsch", "nicht: ", "WikDict"),
            "fr": ("Français", "non : ", "WikDict"),
            "es": ("Español", "no: ", "WikDict"),
            "pl": ("Polski", "nie: ", "WikDict"),
        }
        dictionaries = dict.fromkeys(langs, source)
        first, second = self.directory / "first", self.directory / "second"
        pack(first, "20261222", dictionaries)
        pack(second, "20261222", dictionaries)
        manifest = (first / "manifest.tsv").read_text(encoding="utf-8")
        self.assertEqual(manifest, (second / "manifest.tsv").read_text(encoding="utf-8"))
        header, *lines = manifest.splitlines()
        self.assertEqual(header, "# reader-companion-dicts 1")
        self.assertEqual(len(lines), len(langs))
        for line, lang in zip(lines, langs):
            filename = f"en-{lang}-20261222.tsv.gz"
            compressed = (first / filename).read_bytes()
            self.assertEqual(compressed, (second / filename).read_bytes())
            self.assertEqual(gzip.decompress(compressed), data)
            self.assertEqual(compressed[3] & 8, 0)  # no original filename
            self.assertEqual(compressed[4:8], bytes(4))  # zero mtime
            self.assertEqual(compressed[8], 2)  # maximum compression
            name, negation, via = langs[lang]
            self.assertEqual(line.split("\t"), [
                lang, name, "20261222", "1", str(len(compressed)), str(len(data)),
                hashlib.sha256(compressed).hexdigest(), filename, negation,
                f"Wiktionary via {via}", "CC BY-SA 4.0",
            ])


if __name__ == "__main__":
    unittest.main()
