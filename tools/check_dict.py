import argparse

from build_dict import key


def check_dict(source, min_rows=0, words=None, min_found=0):
    wanted = set()
    if words is not None:
        with open(words, encoding="utf-8") as file:
            wanted = {key(line.strip()) for line in file if line.strip()}

    rows = 0
    previous = b""
    found = set()
    with open(source, encoding="utf-8") as file:
        for rows, line in enumerate(file, 1):
            fields = line.rstrip("\n").split("\t")
            if len(fields) != 5:
                raise ValueError(f"line {rows}: expected 5 fields, got {len(fields)}")
            lookup, headword, _, _, translations = fields
            if not all(field.strip() for field in (lookup, headword, translations)):
                raise ValueError(f"line {rows}: empty key, headword or translation")
            current = lookup.encode("utf-8")
            if current < previous:
                raise ValueError(f"line {rows}: keys out of UTF-8 byte order")
            previous = current
            if current in wanted:
                found.add(current)

    if rows < min_rows:
        raise ValueError(f"expected at least {min_rows} rows, got {rows}")
    if len(found) < min_found:
        raise ValueError(f"expected at least {min_found} words found, got {len(found)}")
    return rows, len(found)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Check a dictionary TSV.")
    parser.add_argument("source")
    parser.add_argument("--min-rows", type=int, required=True)
    parser.add_argument("--words")
    parser.add_argument("--min-found", type=int)
    args = parser.parse_args()
    if (args.words is None) != (args.min_found is None):
        parser.error("--words and --min-found must be used together")
    if args.min_rows < 0 or (args.min_found is not None and args.min_found < 0):
        parser.error("thresholds must be non-negative")
    try:
        rows, found = check_dict(args.source, args.min_rows, args.words, args.min_found or 0)
    except (ValueError, OSError) as error:
        parser.exit(1, f"{error}\n")
    print(f"{rows} rows" + (f", {found} words found" if args.words is not None else ""))
