#!/usr/bin/env bash
# Build and pack the English dictionaries from WikDict and Kaikki.
set -euo pipefail
if [ "$#" -ne 2 ]; then
    echo "Usage: get_dicts.sh OUTDIR VERSION" >&2
    exit 1
fi
TOOLS="$(cd "$(dirname "$0")" && pwd)"
OUTDIR="$1"
VERSION="$2"
WIKDICT_URL="${WIKDICT_URL:-https://download.wikdict.com/dictionaries/sqlite/2_2026-06}"
KAIKKI_EN_URL="${KAIKKI_EN_URL:-https://kaikki.org/dictionary/English/kaikki.org-dictionary-English.jsonl.gz}"
KAIKKI_UK_URL="${KAIKKI_UK_URL:-https://kaikki.org/dictionary/Ukrainian/kaikki.org-dictionary-Ukrainian.jsonl.gz}"
WORK="$(mktemp -d)"
trap 'rm -rf -- "$WORK"' EXIT

for lang in de fr es pl; do
    curl -fL --retry 3 -o "$WORK/en-$lang.sqlite3.part" "${WIKDICT_URL%/}/en-$lang.sqlite3"
    mv "$WORK/en-$lang.sqlite3.part" "$WORK/en-$lang.sqlite3"
    python3 "$TOOLS/build_dict.py" "$WORK/en-$lang.sqlite3" "$WORK/$lang.tsv"
    python3 "$TOOLS/check_dict.py" "$WORK/$lang.tsv" --min-rows 20000
done
curl -fL --retry 3 -o "$WORK/en.jsonl.gz.part" "$KAIKKI_EN_URL"
mv "$WORK/en.jsonl.gz.part" "$WORK/en.jsonl.gz"
curl -fL --retry 3 -o "$WORK/uk.jsonl.gz.part" "$KAIKKI_UK_URL"
mv "$WORK/uk.jsonl.gz.part" "$WORK/uk.jsonl.gz"
python3 "$TOOLS/build_kaikki.py" "$WORK/en.jsonl.gz" "$WORK/uk.jsonl.gz" uk "$WORK/uk.tsv"
python3 "$TOOLS/check_dict.py" "$WORK/uk.tsv" --min-rows 40000
python3 "$TOOLS/pack_dicts.py" "$OUTDIR" "$VERSION" \
    "uk=$WORK/uk.tsv" "de=$WORK/de.tsv" "fr=$WORK/fr.tsv" "es=$WORK/es.tsv" "pl=$WORK/pl.tsv"
