#!/usr/bin/env python3
"""Zips app/guide/ into an EPUB: python3 build_guide.py app/guide app/assets/guide.epub (mimetype first, stored)."""
import os, sys, zipfile
src, out = sys.argv[1], sys.argv[2]
os.makedirs(os.path.dirname(out), exist_ok=True)
with zipfile.ZipFile(out + ".part", "w") as z:
    z.write(os.path.join(src, "mimetype"), "mimetype", zipfile.ZIP_STORED)
    for root, _, files in sorted(os.walk(src)):
        for name in sorted(files):
            path = os.path.join(root, name)
            arc = os.path.relpath(path, src)
            if arc != "mimetype":
                z.write(path, arc, zipfile.ZIP_DEFLATED)
os.replace(out + ".part", out)
