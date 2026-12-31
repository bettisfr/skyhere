<p align="center">
  <img src="docs/logo.png" width="180" alt="SkyHere logo">
</p>

<h1 align="center">SkyHere</h1>

<p align="center"><b>Weather, sky and earthquakes for the place you are in.</b></p>

<p align="center">
  <a href="https://github.com/bettisfr/skyhere/releases/latest/download/SkyHere.apk"><img src="docs/download.png" width="260" alt="Download the APK"></a>
</p>

<p align="center">
  <sub>Android 8 or later · about 2 MB · English and Italian · free, no ads, no account</sub>
</p>

<p align="center">
  <img src="docs/screenshots/forecast.png" width="250" alt="Current weather, warnings and forecast for Rome">
  <img src="docs/screenshots/sky.png" width="250" alt="The path of the Sun and the Moon across the sky">
  <img src="docs/screenshots/events.png" width="250" alt="The next astronomical events, with how well they will be seen">
</p>

SkyHere is a small app I make in my spare time and share as it is. If it is useful to you too, help yourself.

## Install

1. [Download the APK](https://github.com/bettisfr/skyhere/releases/latest/download/SkyHere.apk) on your phone and open it.
2. If Android asks, allow your browser to install apps.
3. That’s it. The app tells you when a new version is out.

Prefer [Obtainium](https://github.com/ImranR98/Obtainium)? Add `https://github.com/bettisfr/skyhere`. Older versions are in the [releases](https://github.com/bettisfr/skyhere/releases).

## What it does

- **Weather**: current conditions, hourly and 10-day forecast, warnings for Italy, air quality
- **Maps**: rain radar, lightning and satellite images
- **Sky**: Sun, Moon, planets, space station passes and aurora
- **Events**: eclipses, conjunctions, meteor showers and more, for the coming year
- **Earthquakes**: the last seven days near you, on a list and a map
- **Tools**: compass, names of the mountains around you, world clocks
- **Alerts**: weather warnings, earthquakes and sky events, each one optional

The [guide](docs/guide.md) covers every feature in detail.

## Data

Forecasts come from Open-Meteo, radar from the Italian Civil Protection and RainViewer, satellite images from EUMETSAT and NOAA, earthquakes from INGV, EMSC and USGS. See [data sources and credits](docs/guide.md#data-sources).

## Feedback

Something wrong, or an idea? [Open an issue](https://github.com/bettisfr/skyhere/issues/new). For a bug, add your phone model, Android version and app version.

## Build it yourself

You need JDK 17 and Android SDK Platform 35.

```sh
git clone https://github.com/bettisfr/skyhere.git
cd skyhere
./gradlew :app:installDebug
```

The debug build installs beside the released app, with its own data. More in the [guide](docs/guide.md#build-and-run).

## The Here apps

<table>
  <tr>
    <td align="center" width="200"><a href="https://github.com/bettisfr/fuelhere"><img src="https://raw.githubusercontent.com/bettisfr/fuelhere/main/docs/logo.png" width="72" alt=""><br><b>FuelHere</b></a><br><sub>Fuel prices around you, on a map.</sub></td>
    <td align="center" width="200"><a href="https://github.com/bettisfr/tvhere"><img src="https://raw.githubusercontent.com/bettisfr/tvhere/main/docs/logo.png" width="72" alt=""><br><b>TvHere</b></a><br><sub>What is on TV, now and in the coming days.</sub></td>
  </tr>
</table>

## License

[GNU GPL v3](LICENSE) or later. Bundled third-party components keep their own licenses.
