#!/usr/bin/env python3
"""Writes app/src/main/assets/peaks.tsv, the named peaks the Mountains tool knows without a connection.

Usage: tools/peaks.py south west north east overpass.json...
The JSON files are Overpass answers for node[natural~"^(peak|volcano)$"][name]; the box is the area they cover.
The first line of the table is the box, the others are latitude, longitude, height and name.
Data (c) OpenStreetMap contributors, ODbL.
"""
import json
import pathlib
import sys

box = [float(value) for value in sys.argv[1:5]]
rows = {}
for path in sys.argv[5:]:
    for node in json.load(open(path, encoding="utf-8"))["elements"]:
        tags = node["tags"]
        name = " ".join(tags["name"].split())
        height = " ".join(tags.get("ele", "").split())
        rows[node["id"]] = (round(node["lat"], 4), round(node["lon"], 4), height, name)
target = pathlib.Path(__file__).parent.parent / "app/src/main/assets/peaks.tsv"
lines = ["\t".join(f"{value:g}" for value in box)]
lines += ["\t".join(map(str, row)) for row in sorted(rows.values(), key=lambda row: (row[0], row[1], row[3]))]
target.write_text("\n".join(lines) + "\n", encoding="utf-8")
print(len(rows), "peaks,", target.stat().st_size // 1024, "KB")
