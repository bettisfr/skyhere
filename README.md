# SkyHere

SkyHere is an Android app for local weather, interactive maps, skywatching, and recent seismic activity in Italy. Use your current location or choose a saved city. The interface follows Android’s language settings and is available in English and Italian.

## Download and updates

Download the signed [SkyHere APK](https://github.com/bettisfr/skyhere/releases/latest/download/SkyHere.apk) from GitHub Releases. You can also share this APK directly. It uses the same update channel. Android asks you to confirm installation and subsequent updates.

SkyHere checks for a new release when opened, at most once a day. You can also use **Settings → About → Check for updates** at any time. Update notices link to the APK download. Future builds from this release channel use the same signing key and a higher Android version code.

The first signed GitHub release uses a different signing key from previous debug builds. Android requires removing the debug build before installing it, which resets the app’s local data.

## Feedback

[Report a bug or suggest an improvement on GitHub](https://github.com/bettisfr/skyhere/issues/new). The same link is in **Settings → About**. For a bug report, include your SkyHere version, Android version, and steps to reproduce it.

## Screenshots

<p>
  <img src="docs/screenshots/forecast.png" width="240" alt="Current weather in Bastia Umbra, regional wind warnings, and the 10-day forecast" />
  <img src="docs/screenshots/hourly-details.png" width="240" alt="Current conditions and the hourly precipitation chart" />
  <img src="docs/screenshots/astronomy.png" width="240" alt="Sun and Moon paths, rise and set times, and lunar phase" />
</p>

<p>
  <img src="docs/screenshots/aurora.png" width="240" alt="Aurora visibility in Abisko, current Kp, and forecast bars" />
  <img src="docs/screenshots/aurora-map.png" width="240" alt="Interactive NOAA aurora map centered on Abisko" />
  <img src="docs/screenshots/iss-sky-track.png" width="240" alt="ISS sky track with direction of travel, peak brightness, and the live phone reticle" />
</p>

<p>
  <img src="docs/screenshots/solar-eclipse-map.png" width="240" alt="The August 2027 solar eclipse map with colored coverage bands and the path of totality" />
  <img src="docs/screenshots/eclipse-point-details.png" width="240" alt="Local eclipse times and 97.7 percent Sun coverage for a point tapped in Tunisia" />
  <img src="docs/screenshots/mercury-transit-map.png" width="240" alt="Mercury transit map showing where all or part of the transit is visible" />
</p>

<p>
  <img src="docs/screenshots/earthquake-event-map.png" width="240" alt="Map centered on an earthquake near Gubbio with its magnitude, depth, and an INGV link" />
</p>

## Features

- Current conditions for the phone's location, with manual search and saved locations. Saved locations show their current weather. When a location's time zone differs from the phone's, the Weather tab shows its local time, the time difference, and its distance from the phone.
- Pull down from the top of Weather, Sky, Events, or Earthquakes to refresh for the phone’s current location. The app also refreshes when you return after five minutes or when the local hour changes.
- A scrollable 24-hour forecast and a 10-day forecast. Daily icons summarize the most frequent condition during daylight hours, with notable events and their approximate times in the day details.
- Hourly charts for precipitation amount and probability, wind and gusts, humidity, actual and feels-like temperatures, UV, pressure, visibility, and freezing level.
- Interactive precipitation radar. Italian locations default to the Protezione Civile radar with five-minute frames and can switch to RainViewer for comparison. Other locations use [RainViewer](https://www.rainviewer.com/) where covered, with two hours of observed frames at ten-minute intervals. Pan, zoom, scrub or play the timeline. Observed lightning is available on the Italian radar.
- Animated satellite imagery with regional Meteosat products where available and a global NOAA infrared mosaic elsewhere. **Meteosat** shows the GeoColour product, which uses natural colours by day and thermal imagery at night. **Infrared** shows the thermal feed at any hour. The map downloads only the visible area from Meteosat and reuses loaded frames during playback.
- Current European AQI value and category, plus hourly concentrations of PM2.5, PM10, ozone, nitrogen dioxide, sulphur dioxide, and desert dust. Each reading is colour-coded using that pollutant’s own thresholds, except dust, which has none. The air quality map uses EEA or CAMS Europe in Europe and the coarser CAMS Global grid elsewhere. Tap an area for its category or AQI value, depending on the source.
- Regional weather warnings for Italian locations, with the hazard, severity, validity period, and a link to the official warning source. In Umbria, warnings are selected by municipality.
- Illustrated weather conditions, including separate symbols for rain, showers, snow, and hail, plus high-contrast snowflakes. [Weather icon catalog](docs/weather-icons.html)
- Matching Sun and Moon path charts with a marker for the current position. Azimuth and elevation update every minute while the app is open and are shown when the body is at or above the horizon.
- Sunrise, solar noon, sunset, civil twilight, polar night, and midnight sun. The Sun card shows today’s maximum solar elevation. During polar night or midnight sun, the whole solar curve stays on one side of the horizon. The table covers today and the next 15 days, with maximum solar elevation and second-resolution sunrise, sunset, and daylight duration. Confirmed local minima and maxima are highlighted.
- Current Moon phase and illuminated percentage, dates of the last and next full and new moons, and a table for today and the next 15 days with phases, illumination, and second-resolution moonrise and moonset.
- Today’s estimated clear-sky viewing windows for Mercury, Venus, Mars, Jupiter, Saturn, Uranus, and Neptune. A green status, coordinates, and access to the sky track appear during a viewing window. Apparent magnitude is shown when the planet is above the horizon and the Sun is below it.
- Full-screen polar sky charts for the Sun, Moon, planets, and ISS. The Moon and planet tracks show the portions where the Sun is below the horizon. The live reticle follows the rear camera’s direction above the horizon when geographic north is available. The panel shows the phone’s azimuth and elevation and labels magnetic readings when geographic north is unavailable.
- Visible ISS passes for the next seven days, with local times, direction of travel, maximum elevation, peak brightness, and a Heavens-Above link. SkyHere saves the orbital elements on disk and reuses them across restarts and location changes.
- Short-term aurora visibility estimates for either hemisphere, based on nearby auroral activity, darkness, and cloud cover. The interactive map shows the NOAA forecast and the selected location. The card also shows the latest estimated Kp and upcoming three-hour Kp forecasts on a scale of 0–9, in local time.
- Upcoming events for the next 12 months in one list by date: conjunctions within 5° among the Moon and the naked-eye planets, lunar occultations of planets and of Aldebaran, Regulus, Spica, and Antares, planetary oppositions, greatest elongations of Mercury and Venus, meteor showers, eclipses, and transits. Only events observable from the selected place are listed. Conjunctions, oppositions, elongations, and showers show the best time to look, direction, height, and a visibility rating that accounts for moonlight during meteor showers. Tap any event for a sky chart of its path, the best moment, and the direction the phone is pointing; eclipses and transits also link to their visibility map. Events and ISS passes within the 16-day forecast show how well they should be seen, from the forecast cloud cover and the event's own conditions.
- A simulation of each solar and lunar eclipse and of the transits of Mercury and Venus as seen from the selected place, with a player at automatic, 1×, 100× or 500× speed, a time slider, and the list of its moments: start, totality or annularity, maximum, and end, with the direction and height of the Sun or Moon.
- A chart of the sky from midnight to midnight, with clouds, the Sun, the Moon, the planets, and ISS passes over daylight, twilight, and night. Tapping it opens the sky as it is now.
- Maps for solar and lunar eclipses and for Mercury and Venus transits. Solar maps show maximum Sun coverage in percentage bands and the path of totality or annularity where applicable. Lunar and transit maps distinguish full and partial visibility. Tap any point for its local times, eclipse coverage and totality duration where available, and a location-specific details link. Calculated visibility boundaries are approximate.
- The Earthquakes tab shows earthquakes from the last seven days. It uses INGV near the phone’s location in Italy, EMSC for selected locations elsewhere in the Euro-Mediterranean region, and USGS for other locations. The default radius is 50 km and can be set from 10 to 500 km in 10 km steps. The minimum magnitude can be set up to 6 in steps of 0.5. The list, map and alerts share it, and the list and map share the colour scale. Tap an event to see its epicentre and open the provider’s event page.
- A Tools tab with a compass, a mountain finder, world clocks, and three world maps. The compass points to true north and shows the phone's elevation with a moving reticle on a 0–90° grid, numeric azimuth marks, and the directions and heights of the Sun and Moon. The mountain finder draws the outline of the land in the direction the phone points, worked out from terrain heights within 150 km, with ridges, shading, and the names, heights, and distances of the peaks in sight, and the towns on that side below; tapping a known mountain corrects the compass. Terrain is downloaded for each new place and kept. The names are downloaded once from this repository; peaks far from Italy are asked to OpenStreetMap. Below the outline are villages in and around Italy and towns of over 10,000 people in the rest of the world. World clocks show the selected location, the phone, UTC, and saved locations. The day and night map shades twilight and night and marks the Sun's subsolar point and its antipode, the equator, the tropics, and the polar circles; tap any point for its place name, sky conditions, local and solar time, sunrise, sunset, and daylight. The time zone map shows the zones in use, coloured by their current offset, with each zone's offset and current time and a mark where it is already tomorrow or still yesterday. Saved world-clock locations have named markers and local-time popups. The distance map measures great-circle distances between two points or along a path of several, with the length of each leg and the total.
- Light, Dark, and System themes, filled or outline weather icons, layouts that adapt to larger Android text sizes, and an adaptive crescent-and-horizon launcher icon.
- Configurable units and time format, including Celsius, Fahrenheit, and Kelvin. The current temperature can show tenths or whole degrees. Defaults are °C, km/h, hPa, and a 24-hour clock. Precipitation is shown in mm.

## Notifications

- ISS alerts are enabled by default at the start of a visible pass. You can also choose 5, 10, or 15 minutes of advance notice. Tapping an alert opens the pass’s sky track.
- Solar eclipse, lunar eclipse, and transit alerts are enabled by default at the start of local visibility. Each has its own setting for 15 minutes, one hour, or one day of advance notice. Tapping an alert opens its section in Events.
- Weather warning alerts are enabled by default for yellow, orange and red warnings in the selected Italian location, with a configurable minimum severity. The app checks about every 15 minutes, registers existing warnings silently at the first check, and alerts for newly detected warnings or increases in severity.
- Conjunction, lunar occultation, opposition, and meteor shower alerts are enabled by default and have separate settings with the same advance notice choices. Conjunction alerts cover pairs within 3°, and shower alerts skip those spoiled by moonlight or a low radiant.
- Solar and orbital event alerts cover the solstices, equinoxes, annual earliest and latest sunrises and sunsets, lunar perigee and apogee, and terrestrial perihelion and aphelion. Each event has its own setting for advance notice. Solar time extremes are calculated for the selected location and civil year; the bundled astronomical calendars cover 2024–2050.
- Earthquake alerts are enabled by default. The phone checks the INGV catalog directly about every 15 minutes, with no server of its own, and alerts for newly listed events near the last detected location in Italy that match the **Earthquakes** settings for radius and minimum magnitude. Tapping an alert opens the epicenter map. Android can defer background checks, so an alert can arrive later than the event.
- Allow Android notifications to receive alerts. Exact alarm access lets Android deliver the locally scheduled astronomy alerts at the selected time.

## Data sources

- Forecasts and location search come from Open-Meteo. Where available, the app uses ItaliaMeteo/ARPAE ICON-2I for the first three days and ECMWF IFS for the extended forecast. Best Match fills in missing forecast fields. [Open-Meteo](https://open-meteo.com/) · [ICON-2I](https://open-meteo.com/en/docs/italia-meteo-arpae-api)
- Open-Meteo supplies rise and set times for the Sun and Moon and daily lunar phase values. SkyHere calculates daylight duration, lunar illumination, primary lunar phase dates, solar noon, civil twilight, and approximate planetary positions and magnitudes on the device. [Open-Meteo forecast API](https://open-meteo.com/en/docs) · [NOAA solar equations](https://gml.noaa.gov/grad/solcalc/solareqns.PDF) · [Paul Schlyter's orbital calculations](https://www.stjarnhimlen.se/comp/ppcomp.html)
- The radar overlays estimated surface rainfall intensity from Radar-DPC on an OpenStreetMap basemap. The radar data and colorized overlay are attributed to Radar-DPC under CC BY-SA 4.0. The map uses Leaflet. [Radar-DPC](https://mappe.protezionecivile.gov.it/it/mappe-e-dashboard-rischi/piattaforma-radar/) · [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) · [OpenStreetMap attribution](https://www.openstreetmap.org/copyright) · [Leaflet licence](app/src/main/assets/radar/LEAFLET-LICENSE)
- Satellite imagery comes from EUMETSAT Meteosat, with NASA Black Marble imagery in the GeoColour night view. The NOAA NESDIS infrared mosaic is available as a fallback. [EUMETSAT GeoColour](https://user.eumetsat.int/catalogue/EO:EUM:DAT:0913) · [NOAA NESDIS](https://www.ospo.noaa.gov/products/imagery/gmgsi/)
- The air quality card uses CAMS data from Open-Meteo. The map uses the European Environment Agency’s modelled air quality index where available in Europe, with CAMS Europe (0.1°) as a fallback and CAMS Global (0.4°) elsewhere. [Open-Meteo Air Quality API](https://open-meteo.com/en/docs/air-quality-api) · [European Air Quality Index](https://airindex.eea.europa.eu/AQI/)
- Regional weather warnings in Umbria come from the Civil Protection regional map API for today and tomorrow, with validity ending at local midnight. [Allerta Meteo Umbria](https://cfumbria.regione.umbria.it/). Elsewhere in Italy (or when the regional service is unavailable), warnings come from the public MeteoAlarm Atom feed. [MeteoAlarm Italy](https://feeds.meteoalarm.org/feeds/meteoalarm-legacy-atom-italy)
- Aurora maps and short-term activity forecasts use NOAA SWPC’s OVATION model. SkyHere estimates local visibility using distance from the forecast activity, solar elevation, and Open-Meteo cloud cover. NOAA also provides the estimated and forecast global Kp index. [NOAA aurora forecast](https://www.spaceweather.gov/products/aurora-30-minute-forecast) · [Estimated Kp](https://services.swpc.noaa.gov/json/planetary_k_index_1m.json) · [Kp forecast](https://services.swpc.noaa.gov/products/noaa-planetary-k-index-forecast.json)
- SkyHere calculates ISS passes with SGP4 using orbital elements from AMSAT. [AMSAT orbital elements](https://www.amsat.org/keplerian-elements/) · [SGP4 license](app/src/main/assets/licenses/sgp4.txt)
- Conjunctions, occultations, oppositions, and elongations are calculated offline with Astronomy Engine by Don Cross. Meteor shower maxima, radiants, and rates come from the 2027 calendar of the International Meteor Organization. [Astronomy Engine](https://github.com/cosinekitty/astronomy) · [MIT license](app/src/main/assets/licenses/astronomy-engine.txt) · [IMO calendar](https://www.imo.net/resources/calendar/)
- Solar eclipse circumstances are calculated offline from NASA/GSFC Besselian elements for 2020–2100, with ΔT = 69 s, the current value, instead of the predicted one. Eclipse predictions by Fred Espenak (NASA GSFC). Lunar eclipses for 2026–2100 use the contact times of the NASA/GSFC Five Millennium Catalog of Lunar Eclipses by Fred Espenak and Jean Meeus, converted to UT with ΔT = 69 s, with Moon and Sun positions computed from JPL DE440s. Transit visibility is estimated offline from the NASA/GSFC catalog and the Sun’s elevation at the selected point. [Solar eclipse elements, NASA/GSFC](https://eclipse.gsfc.nasa.gov/SEcat5/beselm.html) · [Lunar eclipse catalog, NASA/GSFC](https://eclipse.gsfc.nasa.gov/LEcat5/LEcatalog.html) · [Transit predictions by Fred Espenak, NASA/GSFC](https://eclipse.gsfc.nasa.gov/transit/catalog/Visible.html)
- Earthquake data comes from INGV, EMSC and USGS. [EMSC SeismicPortal](https://www.seismicportal.eu/fdsnws/event/1/redoc) · [USGS Earthquake Catalog](https://earthquake.usgs.gov/fdsnws/event/1/) INGV publishes its earthquake data under CC BY 4.0. [INGV earthquake list](https://terremoti.ingv.it/) · [INGV API documentation](https://github.com/INGV/openapi#fdsnws---event) · [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)
- The earthquake map can show the faults of ISPRA’s ITHACA catalogue, downloaded once from this repository, with their original traces: capable faults, which can break the ground surface, Quaternary faults still to investigate, and debated faults. ITHACA is published under CC BY 4.0. [ITHACA](https://ithaca.isprambiente.it/) · [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)
- The time zone map uses Natural Earth's time zones, which are in the public domain. Tapped points on the day and night and distance maps are named with Nominatim reverse geocoding of OpenStreetMap data; time zones for tapped points come from Open-Meteo. [Natural Earth time zones](https://www.naturalearthdata.com/downloads/10m-cultural-vectors/timezones/) · [Nominatim](https://nominatim.org/)
- Live seismograms are the drum images published by IESN, the Perugia Meteorological and Seismic Observatory and SARA for stations in Umbria. [IESN live seismograms](https://www.iesn.it/drum-sismogrammi-in-diretta/)

The app bundles the Roboto typeface, so text looks and measures the same on every phone whatever its system font. [Roboto](https://github.com/googlefonts/roboto-classic) · [SIL Open Font License](app/src/main/assets/licenses/roboto.txt)

The app asks for location access while in use. Android resolves the name of the detected location, and city search remains available if location access is denied or unavailable.

## Build and run

Clone the [SkyHere repository](https://github.com/bettisfr/skyhere) and open the project directory.

Use JDK 17 and Android SDK Platform 35. The app runs on Android 8.0 (API 26) or later. Set `ANDROID_HOME` to your SDK directory or open the project in Android Studio to configure it.

```sh
./gradlew :app:assembleDebug
```

Release and Debug are built from the same application module and source code. The debug build installs as **SkyHere Debug** (`it.skynow.app.debug`). It can run beside the GitHub release (`it.skynow.app`) on the same phone. The two apps keep separate settings and permissions. Attach Android Studio’s debugger to the `it.skynow.app.debug` process.

To build and install Debug on a connected device or running emulator:

```sh
./gradlew :app:installDebug
```

The installable debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. You can copy it to an Android device to install it for testing.

## License

This program is free software: you can redistribute it and/or modify it under the terms of the [GNU General Public License version 3](LICENSE) or, at your option, any later version. Bundled third-party components keep their own licences, listed above.
