import argparse
import gzip
import hashlib
import shutil
from datetime import datetime
from pathlib import Path

from check_dict import check_dict


LANGUAGES = {
    "uk": ("Українська", "не: ", "Wiktionary via Kaikki"),
    "de": ("Deutsch", "nicht: ", "Wiktionary via WikDict"),
    "fr": ("Français", "non : ", "Wiktionary via WikDict"),
    "es": ("Español", "no: ", "Wiktionary via WikDict"),
    "pl": ("Polski", "nie: ", "Wiktionary via WikDict"),
}
LICENSE = "CC BY-SA 4.0"


def pack(outdir, version, dictionaries):
    version = str(version)
    if len(version) != 8 or not version.isascii() or not version.isdecimal():
        raise ValueError("version must be YYYYMMDD")
    datetime.strptime(version, "%Y%m%d")
    outdir = Path(outdir)
    outdir.mkdir(parents=True, exist_ok=True)
    manifest = ["# reader-companion-dicts 1"]
    for lang, source in dictionaries.items():
        name, negation, origin = LANGUAGES[lang]
        source = Path(source)
        rows, _ = check_dict(source)
        filename = f"en-{lang}-{version}.tsv.gz"
        output = outdir / filename
        part = output.with_name(output.name + ".part")
        with source.open("rb") as raw, part.open("wb") as compressed:
            with gzip.GzipFile(filename="", mode="wb", fileobj=compressed, compresslevel=9, mtime=0) as gz:
                shutil.copyfileobj(raw, gz)
        digest = hashlib.sha256()
        with part.open("rb") as file:
            for block in iter(lambda: file.read(1024 * 1024), b""):
                digest.update(block)
        part.replace(output)
        fields = (lang, name, version, rows, output.stat().st_size, source.stat().st_size,
                  digest.hexdigest(), filename, negation, origin, LICENSE)
        manifest.append("\t".join(map(str, fields)))
        print(f"{filename}: {rows} rows, {output.stat().st_size} bytes")

    part = outdir / "manifest.tsv.part"
    part.write_text("\n".join(manifest) + "\n", encoding="utf-8")
    part.replace(outdir / "manifest.tsv")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Pack dictionary TSVs and write a manifest.")
    parser.add_argument("outdir", type=Path)
    parser.add_argument("version")
    parser.add_argument("dictionaries", nargs="+", metavar="lang=path.tsv")
    args = parser.parse_args()
    dictionaries = {}
    for spec in args.dictionaries:
        lang, sep, source = spec.partition("=")
        if not sep or lang not in LANGUAGES or not source or lang in dictionaries:
            parser.error(f"invalid or duplicate dictionary: {spec}")
        dictionaries[lang] = source
    try:
        pack(args.outdir, args.version, dictionaries)
    except (ValueError, OSError) as error:
        parser.exit(1, f"{error}\n")
