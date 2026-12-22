import argparse
import gzip
import json
import re
from itertools import chain
from pathlib import Path

from build_dict import clean, clean_translation, key, unstress, write_rows


POS = {
    "adj": "adjective", "adv": "adverb", "name": "proper_noun",
    "num": "numeral", "prep": "preposition", "pron": "pronoun",
    "conj": "conjunction", "det": "determiner", "intj": "interjection",
    "prep_phrase": "prepositional_phrase", "article": "determiner",
}
SKIP_POS = {"character", "symbol", "suffix", "prefix", "infix", "interfix", "abbrev", "name"}
SKIP_TAGS = {"letter", "obsolete", "archaic", "rare", "dialectal", "nonstandard", "misspelling"}
PAREN = re.compile(r"\([^()]*\)|\[[^\]]*\]")
HEAD = re.compile(r"[A-Za-z][A-Za-z' -]{0,30}")
EXTRA_UK = Path(__file__).with_name("extra-uk.tsv")


def read_entries(source, lang):
    with gzip.open(source, "rt", encoding="utf-8") as file:
        for line in file:
            entry = json.loads(line)
            if entry.get("lang_code") == lang:
                yield entry


def add(entries, headword, pos, gloss, translation):
    senses = entries.setdefault(headword, {}).setdefault(pos, {})
    senses.setdefault(gloss, {})[translation] = None


def direct_entries(source, lang):
    entries = {}
    for entry in read_entries(source, "en"):
        headword = clean(unstress(entry.get("word")))
        if not headword:
            continue
        pos = entry.get("pos") or ""
        pos = clean(POS.get(pos, pos)).lower()
        for sense in chain((entry,), entry.get("senses") or []):
            glosses = sense.get("glosses") or []
            for trans in sense.get("translations") or []:
                if (trans.get("lang_code") or trans.get("code")) != lang:
                    continue
                word = clean_translation(trans.get("word"), remove_grave=True)
                gloss = clean(unstress(trans.get("sense") or (glosses[0] if glosses else "")))
                if word:
                    add(entries, headword, pos, gloss, word)
    return entries


def inverted_entries(source, lang, direct_keys):
    entries = {}
    for entry in read_entries(source, lang):
        pos = entry.get("pos") or ""
        if pos in SKIP_POS:
            continue
        word = clean_translation(entry.get("word"), remove_grave=True)
        if not word:
            continue
        for sense in entry.get("senses") or []:
            if "form_of" in sense or "alt_of" in sense or SKIP_TAGS.intersection(sense.get("tags") or []):
                continue
            glosses = sense.get("glosses") or []
            if not glosses:
                continue
            gloss = " ".join(unstress(glosses[0]).split())
            for piece in re.split(r"[,;]", PAREN.sub("", gloss)):
                headword = " ".join(piece.split()).rstrip(" .!")   # spaces are left where a parenthesis was
                if pos == "verb" and headword.startswith("to "):
                    headword = headword[3:]
                if HEAD.fullmatch(headword) and len(headword.split()) <= 3 and key(headword) not in direct_keys:
                    add(entries, headword, clean(POS.get(pos, pos)).lower(), gloss, word)
    return entries


def entry_rows(entries):
    for headword, parts in entries.items():
        for pos, senses in parts.items():
            for gloss, translations in senses.items():
                yield headword, pos, gloss, ", ".join(translations)


def extra_rows():
    with EXTRA_UK.open(encoding="utf-8") as file:
        for line in file:
            headword, pos, gloss, translations = line.rstrip("\n").split("\t")
            yield clean(headword), clean(pos), clean(gloss), clean_translation(translations, remove_grave=True)


def build(english, foreign, lang, output):
    direct = direct_entries(english, lang)
    # Follow the merge rule: a direct lookup key takes precedence over all inverted senses.
    inverted = inverted_entries(foreign, lang, {key(headword) for headword in direct})
    extra = extra_rows() if lang == "uk" else ()
    write_rows(chain(extra, entry_rows(direct), entry_rows(inverted)), Path(output))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Convert Kaikki JSONL dumps to a sorted TSV.")
    parser.add_argument("english", type=Path)
    parser.add_argument("foreign", type=Path)
    parser.add_argument("lang")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    if any(args.output.exists() and args.output.samefile(source) for source in (args.english, args.foreign)):
        parser.error("source and output must be different files")
    build(args.english, args.foreign, args.lang, args.output)
