#!/usr/bin/env python3
"""Writes data/mountains/peaks, the named peaks the Mountains tool downloads for the area around a place.

Usage: tools/peaks.py south west north east cities500.txt overpass.tsv...
The box is the area covered, in even degrees. The tables are Overpass answers, sent with a User-Agent that has a version, for
  [out:csv(::id,::lat,::lon,ele,name,"name:it","name:en";false)];node["natural"~"^(peak|volcano)$"]["name"](south,west,north,east);out;
cities500.txt is from https://download.geonames.org/export/dump/ and tells which peaks are in Italy: those whose
nearest town is. Abroad only the highest of the peaks close together is kept, to make the table smaller.
There is a file for each square of 2 degrees, named by its south-west corner; without peaks it is empty, which tells
the app that the square is covered. Lines are latitude, longitude, height, name and, when they are others, the
Italian and the English name, from south to north.
Data (c) OpenStreetMap contributors, ODbL.
"""
import math
import pathlib
import re
import sys

ABROAD_KM = 1.5
SQUARE = .1
FILE_DEGREES = 2

south, west, north, east = (int(value) for value in sys.argv[1:5])
towns = {}
for line in open(sys.argv[5], encoding="utf-8"):
    cells = line.split("\t")
    latitude, longitude = float(cells[4]), float(cells[5])
    towns.setdefault((int(latitude // SQUARE), int(longitude // SQUARE)), []).append((latitude, longitude, cells[8]))
peaks = {}
for path in sys.argv[6:]:
    for line in open(path, encoding="utf-8"):
        cells = line.rstrip("\n").split("\t")
        if len(cells) == 7:
            height, name, italian, english = (" ".join(cell.split()) for cell in cells[3:])
            names = (name, "" if italian == name else italian, "" if english == name else english)
            peaks[cells[0]] = (float(cells[1]), float(cells[2]), height, *names)


def apart(a, b):
    return math.hypot(a[0] - b[0], (a[1] - b[1]) * math.cos(math.radians(a[0]))) * 111.2


def near(squares, place, reach, size):
    row, column = int(place[0] // size), int(place[1] // size)
    for y in range(row - reach, row + reach + 1):
        for x in range(column - reach, column + reach + 1):
            yield from squares.get((y, x), ())


def in_italy(peak):
    for reach in (1, 4):
        closest = min(near(towns, peak, reach, SQUARE), key=lambda town: apart(peak, town), default=None)
        if closest:
            return closest[2] == "IT"
    return False


def height(peak):
    number = re.match(r"\d+(?:[.,]\d+)?", peak[2])
    return float(number[0].replace(",", ".")) if number else -1


# The highest first, so that each is compared only with higher ones already kept.
kept, squares, italian = [], {}, 0
for peak in sorted(peaks.values(), key=lambda peak: (-height(peak), peak)):
    if in_italy(peak):
        italian += 1
    elif any(apart(peak, other) < ABROAD_KM for other in near(squares, peak, 1, .025)):
        continue
    kept.append(peak)
    squares.setdefault((int(peak[0] // .025), int(peak[1] // .025)), []).append(peak)
files = {(row, column): [] for row in range(south, north, FILE_DEGREES) for column in range(west, east, FILE_DEGREES)}
for peak in sorted(kept):
    corner = tuple(math.floor(value / FILE_DEGREES) * FILE_DEGREES for value in peak[:2])
    if corner in files:
        files[corner].append("\t".join((f"{peak[0]:.4f}", f"{peak[1]:.4f}", *peak[2:])).rstrip("\t") + "\n")
folder = pathlib.Path(__file__).parent.parent / "data/mountains/peaks"
folder.mkdir(parents=True, exist_ok=True)
for (row, column), lines in files.items():
    (folder / f"{row}_{column}.tsv").write_text("".join(lines), encoding="utf-8")
print(len(peaks), "peaks read,", sum(map(len, files.values())), "kept,", italian, "in Italy,", len(files), "files")
