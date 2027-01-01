#!/usr/bin/env python3
"""Writes app/src/main/assets/radar/time-zones.js, the zones and the date line of the time zone map.

Usage: tools/timezones.py combined-with-oceans-now.json [release]
From timezones-with-oceans-now.geojson.zip of https://github.com/evansiroky/timezone-boundary-builder (ODbL), where
places that keep the same time from now on are one zone. Needs shapely 2.1 or later.
"""
import datetime
import json
import pathlib
import sys
import zoneinfo

import shapely
import shapely.affinity
from shapely.geometry import LineString, box, shape

GRID = .01  # Degrees: borders are snapped to it, so that neighbours share them exactly.
TOLERANCE = .1  # Degrees: bends smaller than this are straightened.
SMALLEST = .01  # Square degrees: smaller pieces go to the zone around them.
EDGE = 85.06  # The map ends at 85.05° of latitude.
# Where the date changes, from the north to the south pole, as maps draw it: latitude and longitude east of Greenwich.
# In the source the open sea follows the 180° meridian instead, with a ring around each island beyond it.
DATE_LINE = [
    (90, 180), (75, 180), (72.76, 183.9), (70.51, 187.48), (67.98, 191), (65.49, 190.99), (62.93, 185.99),
    (59.5, 180), (56.33, 174.93), (53, 170), (47.99, 180), (-2.51, 180), (-2.51, 201.51), (-0.23, 201.51),
    (1.51, 199.36), (4.92, 199.36), (4.94, 204.46), (-9.99, 210), (-11.62, 210), (-11.64, 205.43), (-5.84, 203.92),
    (-5.84, 190.6), (-9.43, 189.01), (-11.06, 188.71), (-13.97, 189), (-14.43, 188.76), (-15, 187.5),
    (-45.02, 187.48), (-50.99, 180), (-90, 180),
]

def standard(name):
    """The offset in hours out of summer time, for a phone that does not know the zone."""
    zone = zoneinfo.ZoneInfo(name)
    year = datetime.date.today().year
    return min(datetime.datetime(year, month, 1, tzinfo=zone).utcoffset().total_seconds() / 3600 for month in (1, 7))


source = json.load(open(sys.argv[1], encoding="utf-8"))["features"]
names = [feature["properties"]["tzid"] for feature in source]
world = box(-180, -EDGE, 180, EDGE)
areas = [shapely.make_valid(shape(feature["geometry"])) for feature in source]
# Snap and cut all borders together, then give each face to a zone: the smallest where zones overlap.
date_line = LineString([(longitude, latitude) for latitude, longitude in DATE_LINE])
# The middle of the ocean too, where UTC+13 and UTC+14 meet and where New Zealand's sea ends.
cuts = [date_line, LineString([(195, -12), (195, 5)]), LineString([(180, -25), (190, -25)])]
cuts += [shapely.affinity.translate(cut, -360) for cut in cuts]
lines = shapely.union_all([area.boundary for area in areas] + [world.boundary] + [cut.intersection(world) for cut in cuts],
                          grid_size=GRID)
faces = [face for face in shapely.get_parts(shapely.polygonize([lines])) if world.contains(face.representative_point())]
order = sorted(range(len(areas)), key=lambda i: areas[i].area)
rank = {zone: position for position, zone in enumerate(order)}
tree = shapely.STRtree(areas)
owner = [None] * len(faces)
for face, zone in tree.query([face.representative_point() for face in faces], predicate="intersects").T:
    if faces[face].area >= SMALLEST and (owner[face] is None or rank[zone] < rank[owner[face]]):
        owner[face] = int(zone)
# Slivers and gaps join the neighbour with the longest shared border, from the largest down.
near = shapely.STRtree(faces)
waiting = sorted((i for i in range(len(faces)) if owner[i] is None), key=lambda i: -faces[i].area)
while waiting:
    left = []
    for i in waiting:
        shared = {}
        for other in near.query(faces[i], predicate="intersects"):
            if owner[other] is not None:
                shared[owner[other]] = shared.get(owner[other], 0) + faces[i].intersection(faces[other]).length
        best = max(shared, key=shared.get, default=None)
        if best is None or shared[best] == 0:
            left.append(i)
        else:
            owner[i] = best
    if len(left) == len(waiting):
        sys.exit(f"{len(left)} faces without a neighbour")
    waiting = left
# The sea between the 180° meridian and the date line keeps the date of its side.
west = shapely.Polygon([(140, 90), *date_line.coords, (140, -90)])
moved = {}
for i, face in enumerate(faces):
    point = face.representative_point()
    longitude, latitude = point.x % 360, point.y
    if not 160 < longitude < 215 or latitude < -60:
        continue
    ahead = west.contains(shapely.Point(longitude, latitude))
    if ahead == (standard(names[owner[i]]) > 0):
        continue
    if not ahead:
        zone = "America/Adak"
    elif latitude > 40:
        zone = "Pacific/Fiji"  # Also the far east of Russia.
    elif longitude > 195:
        zone = "Pacific/Kiritimati"
    else:
        zone = "Pacific/Tongatapu" if latitude > -25 else "Pacific/Auckland"
    key = names[owner[i]], zone
    moved[key] = moved.get(key, 0) + face.area
    owner[i] = names.index(zone)
print("moved across the date line, square degrees:", {key: round(area, 2) for key, area in moved.items()})
used = sorted(set(owner))
zones = [shapely.union_all([face for face, zone in zip(faces, owner) if zone == index]) for index in used]
if not shapely.coverage_is_valid(zones):
    sys.exit("The zones overlap or leave gaps")
zones = shapely.coverage_simplify(zones, TOLERANCE)


def rounded(ring):
    return [[round(x, 2), round(y, 2)] for x, y in ring.coords]


features = []
for index, zone in zip(used, zones):
    for part in shapely.get_parts(zone):
        features.append({"type": "Feature", "properties": {"zone": standard(names[index]), "tz": names[index]},
                         "geometry": {"type": "Polygon", "coordinates": [rounded(part.exterior), *map(rounded, part.interiors)]}})

release = f" {sys.argv[2]}" if len(sys.argv) > 2 else ""
compact = {"ensure_ascii": False, "separators": (",", ":")}
target = pathlib.Path(__file__).parent.parent / "app/src/main/assets/radar/time-zones.js"
target.write_text(f"""'use strict';
// Made by tools/timezones.py from timezone-boundary-builder{release}, © OpenStreetMap contributors, ODbL 1.0, simplified.
self.timeZones = {json.dumps({"type": "FeatureCollection", "features": features}, **compact)};
// Where the date changes, from the north to the south pole: latitude and longitude east of Greenwich.
self.dateLine = {json.dumps(DATE_LINE, **compact)};
""", encoding="utf-8")
print(len(used), "zones,", len(features), "pieces,", target.stat().st_size // 1024, "KB")
