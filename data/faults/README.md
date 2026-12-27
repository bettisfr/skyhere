# Faults for the earthquake map

SkyHere downloads `ithaca-faults.json` the first time the fault layer is shown and keeps it in its cache.

Faults of Italy from ISPRA [ITHACA](https://ithaca.isprambiente.it/), [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/), downloaded 2026-12-04. Each is `[name, system, kinematics, activity class, [[lat, lon, lat, lon, ...], ...]]`.

- Kinematics: N normal, R reverse, T strike-slip, NO/RO oblique, A anticline; D right-lateral, S left-lateral.
- Activity: 0 historical (<3,000 years), 1 Holocene (<10,000), 2 10,000-22,000, 3 Late Pleistocene, 4 Middle Pleistocene; 5 Quaternary faults still to investigate, 6 debated faults (ITHACA keeps both apart from the capable faults).
