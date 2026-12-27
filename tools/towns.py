#!/usr/bin/env python3
"""Writes data/mountains/towns, the towns named under the Mountains tool's outline.

Usage: tools/towns.py cities500.txt alternate-names-IT.txt
Both come from https://download.geonames.org/export/dump/ (cities500.zip and alternatenames/IT.zip), CC BY 4.0.
There is a file for each square of 5 degrees with towns, named by its south-west corner.
Each line has latitude, longitude, importance, name and, when it is another, the Italian name.
The importance is the power of ten of the population, and half more for the seat of a municipality.
"""
import math
import pathlib
import sys

# Every village in and around Italy, elsewhere only towns, to keep the table small.
SOUTH, WEST, NORTH, EAST = 35, 5.5, 48, 19.5
VILLAGE, TOWN = 500, 10_000
FILE_DEGREES = 5
italian = {}
for line in open(sys.argv[2], encoding="utf-8"):
    cells = line.rstrip("\n").split("\t")
    if cells[2] != "it" or "1" in cells[6:8]:
        continue
    preferred = cells[4] == "1"
    if cells[3].startswith(("Provincia ", "Comune ")):
        continue
    if preferred or cells[1] not in italian:
        italian[cells[1]] = cells[3]
rows = []
for line in open(sys.argv[1], encoding="utf-8"):
    cells = line.split("\t")
    latitude, longitude, population = float(cells[4]), float(cells[5]), int(cells[14])
    # PPLX is a part of a town.
    around_italy = SOUTH <= latitude <= NORTH and WEST <= longitude <= EAST
    if cells[7] == "PPLX" or population < (VILLAGE if around_italy else TOWN):
        continue
    name, local = cells[1], italian.get(cells[0], "")
    if local.lower() == name.lower():
        name = local
    importance = math.log10(population) + (.5 if cells[7].startswith("PPLA") or cells[7] == "PPLC" else 0)
    rows.append((round(latitude, 3), round(longitude, 3), round(importance, 1), name, "" if local == name else local))
rows.sort()
files = {}
for row in rows:
    corner = tuple(math.floor(value / FILE_DEGREES) * FILE_DEGREES for value in row[:2])
    files.setdefault(corner, []).append("\t".join(map(str, row)).rstrip("\t") + "\n")
folder = pathlib.Path(__file__).parent.parent / "data/mountains/towns"
folder.mkdir(parents=True, exist_ok=True)
for (row, column), lines in files.items():
    (folder / f"{row}_{column}.tsv").write_text("".join(lines), encoding="utf-8")
print(len(rows), "towns,", len(files), "files")
