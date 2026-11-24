#!/usr/bin/env python3
"""Shrinks Natural Earth admin-0 country borders into the compact JSON the app reads
for offline 'At sea / territorial waters / country' detection.

Output: [{"n": name, "b": [minLon, minLat, maxLon, maxLat], "p": [[outerRing, hole...], ...]}]
where each ring is a flat [lon, lat, lon, lat, ...] list.
"""
import json
import sys


def flat(ring):
    out = []
    for pt in ring:
        out.append(round(pt[0], 3))
        out.append(round(pt[1], 3))
    return out


def main(src, dst):
    with open(src, encoding="utf-8") as f:
        data = json.load(f)
    countries = []
    for feat in data["features"]:
        props = {k.upper(): v for k, v in feat["properties"].items()}
        name = props.get("ADMIN") or props.get("NAME_LONG") or props.get("NAME")
        geom = feat.get("geometry")
        if not name or not geom:
            continue
        polys = [geom["coordinates"]] if geom["type"] == "Polygon" else geom["coordinates"]
        out_polys = []
        min_lon = min_lat = 1e9
        max_lon = max_lat = -1e9
        for poly in polys:
            rings = [flat(r) for r in poly if len(r) >= 3]
            if not rings:
                continue
            outer = rings[0]
            for i in range(0, len(outer), 2):
                min_lon = min(min_lon, outer[i]); max_lon = max(max_lon, outer[i])
                min_lat = min(min_lat, outer[i + 1]); max_lat = max(max_lat, outer[i + 1])
            out_polys.append(rings)
        if out_polys:
            countries.append({"n": name, "b": [min_lon, min_lat, max_lon, max_lat], "p": out_polys})
    with open(dst, "w", encoding="utf-8") as f:
        json.dump(countries, f, separators=(",", ":"), ensure_ascii=False)
    print(f"wrote {len(countries)} countries to {dst}")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
