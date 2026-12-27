#!/usr/bin/env python3
"""Writes app/src/main/assets/towns.tsv, the towns of Italy and around it named under the Mountains tool's outline.

Usage: tools/towns.py cities500.txt alternate-names-IT.txt
Both come from https://download.geonames.org/export/dump/ (cities500.zip and alternatenames/IT.zip), CC BY 4.0.
Each line has latitude, longitude, importance, name and, when it is another, the Italian name.
The importance is the power of ten of the population, and half more for the seat of a municipality.
"""
import math
import pathlib
import sys

SOUTH, WEST, NORTH, EAST = 35, 5.5, 48, 19.5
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
    if not (SOUTH <= latitude <= NORTH and WEST <= longitude <= EAST) or cells[7] == "PPLX" or population < 500:
        continue
    name, local = cells[1], italian.get(cells[0], "")
    if local.lower() == name.lower():
        name = local
    importance = math.log10(population) + (.5 if cells[7].startswith("PPLA") or cells[7] == "PPLC" else 0)
    rows.append((round(latitude, 3), round(longitude, 3), round(importance, 1), name, "" if local == name else local))
rows.sort()
target = pathlib.Path(__file__).parent.parent / "app/src/main/assets/towns.tsv"
target.write_text("".join("\t".join(map(str, row)).rstrip("\t") + "\n" for row in rows), encoding="utf-8")
print(len(rows), "towns,", target.stat().st_size // 1024, "KB")
