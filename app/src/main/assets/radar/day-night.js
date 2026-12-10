'use strict';

// Where it is day, twilight and night now: the shade deepens with the Sun's depth below the horizon,
// from sunset (−0.833°) to the end of astronomical twilight (−18°).
let map;
let strings;
let shade;
let sunMarker;
let timeFormat;
let zoneFormat;
let tapCount = 0;
// The time zone map shows zones only; the day and night map shows the Sun's light only.
let zonesMode = false;
let zoneLayer;
let zoneLabels;
let hourFormat;

const zoneColors = ['#7fa6d6', '#e0b25c', '#8cc084', '#d68f8f'];

// Whole-hour zones cycle through four colours, so neighbours always differ; the odd ones get their own.
function zoneColor(offset) {
    if (offset !== Math.round(offset)) return '#b48ad6';
    return zoneColors[((Math.round(offset) % 4) + 4) % 4];
}

// The offset a polygon's zone has now, summer time included when the zone has a name; else its standard one.
function currentOffset(feature, now) {
    const zone = feature.properties.tz;
    if (zone) {
        try {
            const parts = new Intl.DateTimeFormat('en', {timeZone: zone, timeZoneName: 'longOffset'}).formatToParts(now);
            const match = (parts.find(part => part.type === 'timeZoneName')?.value || '').match(/GMT([+-])(\d{2}):(\d{2})/);
            if (match) return (match[1] === '-' ? -1 : 1) * (Number(match[2]) + Number(match[3]) / 60);
            return 0;
        } catch (error) { }
    }
    return feature.properties.zone;
}

function offsetLabel(hours) {
    if (hours === 0) return 'UTC';
    const whole = Math.floor(Math.abs(hours));
    const minutes = Math.round((Math.abs(hours) - whole) * 60);
    return `${hours < 0 ? '−' : '+'}${whole}${minutes ? ':' + String(minutes).padStart(2, '0') : ''}`;
}

// Natural Earth's time zones, as countries and the sea keep them, coloured so that neighbours differ.
function drawZones() {
    zoneLayer = L.geoJSON(self.timeZones, {
        interactive: false,
        attribution: '<a href="https://www.naturalearthdata.com/">Natural Earth</a>',
        style: feature => ({
            color: '#273b6a', weight: .8, opacity: .5,
            fillColor: zoneColor(feature.properties.zone), fillOpacity: .3,
        }),
    });
    zoneLabels = L.layerGroup();
}

// One label per offset in view, on the largest piece of it, with the time there now.
function placeZoneLabels() {
    if (!map.hasLayer(zoneLayer)) return;
    zoneLabels.clearLayers();
    const now = Date.now();
    const view = map.getBounds();
    const largest = new Map();
    zoneLayer.eachLayer(layer => {
        const bounds = layer.getBounds();
        if (!bounds.isValid() || !view.intersects(bounds)) return;
        const visible = L.latLngBounds(
            [Math.max(bounds.getSouth(), view.getSouth()), Math.max(bounds.getWest(), view.getWest())],
            [Math.min(bounds.getNorth(), view.getNorth()), Math.min(bounds.getEast(), view.getEast())]);
        const corner = map.latLngToContainerPoint(visible.getNorthWest());
        const opposite = map.latLngToContainerPoint(visible.getSouthEast());
        const width = opposite.x - corner.x;
        const height = opposite.y - corner.y;
        if (width < 40 || height < 30) return;
        const offset = currentOffset(layer.feature, now);
        const area = width * height;
        if ((largest.get(offset)?.area ?? 0) < area) largest.set(offset, {area, center: visible.getCenter()});
    });
    const placed = [];
    const ordered = [...largest].sort((a, b) => b[1].area - a[1].area);
    for (const [offset, {center}] of ordered) {
        const point = map.latLngToContainerPoint(center);
        if (placed.some(other => Math.abs(other.x - point.x) < 50 && Math.abs(other.y - point.y) < 32)) continue;
        placed.push(point);
        const hour = hourFormat.format(new Date(now + offset * 3600000));
        L.marker(center, {
            interactive: false, keyboard: false,
            icon: L.divIcon({className: 'zone-label', html: `${offsetLabel(offset)}<br><span class="hour">${hour}</span>`,
                iconSize: [48, 28], iconAnchor: [24, 14]}),
        }).addTo(zoneLabels);
    }
}

function showZones() {
    zoneLayer.addTo(map);
    zoneLabels.addTo(map);
    placeZoneLabels();
}

function radians(degrees) { return degrees * Math.PI / 180; }
function degrees(radians) { return radians * 180 / Math.PI; }

// NOAA's solar calculator: the Sun's declination and the point under it, like SkyPosition.subsolarPoint.
function subsolarPoint(time) {
    const century = (time / 86400000 + 2440587.5 - 2451545) / 36525;
    const meanLongitude = radians(((280.46646 + century * (36000.76983 + century * 0.0003032)) % 360 + 360) % 360);
    const anomaly = radians(357.52911 + century * (35999.05029 - 0.0001537 * century));
    const eccentricity = 0.016708634 - century * (0.000042037 + 0.0000001267 * century);
    const center = Math.sin(anomaly) * (1.914602 - century * (0.004817 + 0.000014 * century))
        + Math.sin(2 * anomaly) * (0.019993 - 0.000101 * century) + Math.sin(3 * anomaly) * 0.000289;
    const node = radians(125.04 - 1934.136 * century);
    const apparentLongitude = radians(degrees(meanLongitude) + center - 0.00569 - 0.00478 * Math.sin(node));
    const obliquity = radians(23 + (26 + (21.448 - century * (46.815 + century * (0.00059 - century * 0.001813))) / 60) / 60
        + 0.00256 * Math.cos(node));
    const declination = Math.asin(Math.sin(obliquity) * Math.sin(apparentLongitude));
    const y = Math.tan(obliquity / 2) ** 2;
    const equation = 4 * degrees(y * Math.sin(2 * meanLongitude) - 2 * eccentricity * Math.sin(anomaly)
        + 4 * eccentricity * y * Math.sin(anomaly) * Math.cos(2 * meanLongitude)
        - 0.5 * y * y * Math.sin(4 * meanLongitude) - 1.25 * eccentricity * eccentricity * Math.sin(2 * anomaly));
    const utcMinutes = (((time % 86400000) + 86400000) % 86400000) / 60000;
    const longitude = (((720 - utcMinutes - equation) / 4 + 180) % 360 + 360) % 360 - 180;
    return [degrees(declination), longitude];
}

// How dark the sky is for a solar elevation: 0 by day, rising through twilight to 1 at night.
function darkness(elevation) {
    if (elevation >= -0.833) return 0;
    return Math.min(1, (-0.833 - elevation) / (18 - 0.833));
}

const NightShade = L.GridLayer.extend({
    createTile(coords) {
        const size = this.getTileSize();
        const tile = document.createElement('canvas');
        tile.width = size.x;
        tile.height = size.y;
        const context = tile.getContext('2d');
        const image = context.createImageData(size.x, size.y);
        const [sunLatitude, sunLongitude] = this.sun;
        const sinDeclination = Math.sin(radians(sunLatitude));
        const cosDeclination = Math.cos(radians(sunLatitude));
        const step = 1;
        for (let y = 0; y < size.y; y += step) {
            const latitude = radians(map.unproject([0, coords.y * size.y + y + step / 2], coords.z).lat);
            const sinLatitude = Math.sin(latitude);
            const cosLatitude = Math.cos(latitude);
            for (let x = 0; x < size.x; x += step) {
                const longitude = map.unproject([coords.x * size.x + x + step / 2, 0], coords.z).lng;
                const hourAngle = radians(longitude - sunLongitude);
                const elevation = degrees(Math.asin(sinLatitude * sinDeclination + cosLatitude * cosDeclination * Math.cos(hourAngle)));
                // Twilight shades in at once to a third, then deepens to the full night.
                const dark = darkness(elevation);
                const alpha = dark === 0 ? 0 : Math.round(255 * (0.25 + 0.4 * dark));
                for (let dy = 0; dy < step && y + dy < size.y; dy++) {
                    for (let dx = 0; dx < step && x + dx < size.x; dx++) {
                        const index = ((y + dy) * size.x + x + dx) * 4;
                        image.data[index] = 10;
                        image.data[index + 1] = 20;
                        image.data[index + 2] = 60;
                        image.data[index + 3] = alpha;
                    }
                }
            }
        }
        context.putImageData(image, 0, 0);
        return tile;
    },
});

function elevationAt(time, latitude, longitude) {
    const [sunLatitude, sunLongitude] = subsolarPoint(time);
    return degrees(Math.asin(Math.sin(radians(latitude)) * Math.sin(radians(sunLatitude))
        + Math.cos(radians(latitude)) * Math.cos(radians(sunLatitude)) * Math.cos(radians(longitude - sunLongitude))));
}

// Sunrise and sunset in the point's solar day, found by scanning it every two minutes.
function sunTimes(now, latitude, longitude) {
    const day = 86400000;
    const shift = longitude / 360 * day;
    const start = Math.floor((now + shift) / day) * day - shift;
    const step = 120000;
    let rise = null;
    let set = null;
    let above = 0;
    let previous = elevationAt(start, latitude, longitude) + 0.833;
    for (let time = start + step; time <= start + day; time += step) {
        const value = elevationAt(time, latitude, longitude) + 0.833;
        if (value > 0) above += step;
        if (previous <= 0 && value > 0 && rise === null) rise = time - step * value / (value - previous);
        if (previous > 0 && value <= 0 && set === null) set = time - step * value / (value - previous);
        previous = value;
    }
    return {rise, set, daylight: above};
}

function skyState(elevation) {
    if (elevation > -0.833) return strings.stateDay.replace('%1$s', Math.round(elevation));
    if (elevation > -6) return strings.stateCivil;
    if (elevation > -12) return strings.stateNautical;
    if (elevation > -18) return strings.stateAstronomical;
    return strings.stateNight;
}

function duration(milliseconds) {
    const minutes = Math.round(milliseconds / 60000);
    return `${Math.floor(minutes / 60)} h ${String(minutes % 60).padStart(2, '0')} min`;
}

function showPoint(latlng) {
    const latitude = latlng.lat;
    const longitude = ((latlng.lng + 180) % 360 + 360) % 360 - 180;
    const now = Date.now();
    const elevation = elevationAt(now, latitude, longitude);
    const solar = new Date(now + longitude / 360 * 86400000);
    const solarClock = `${String(solar.getUTCHours()).padStart(2, '0')}:${String(solar.getUTCMinutes()).padStart(2, '0')}`;
    const times = sunTimes(now, latitude, longitude);
    const content = document.createElement('div');
    const line = (text, bold) => {
        const element = document.createElement('div');
        element.textContent = text;
        if (bold) element.style.fontWeight = '600';
        content.append(element);
        return element;
    };
    const name = line(strings.locating, true);
    name.style.fontSize = '15px';
    if (!zonesMode) line(skyState(elevation), true);
    line(`${coordinate(latitude, strings.cardinals[0], strings.cardinals[2])}, ${coordinate(longitude, strings.cardinals[1], strings.cardinals[3])}`);
    const clock = line(strings.solarTime.replace('%1$s', solarClock));
    let sun = null;
    const showSun = format => {
        if (times.rise === null && times.set === null) return;
        const parts = [];
        if (times.rise !== null) parts.push(strings.sunrise.replace('%1$s', format.format(times.rise)));
        if (times.set !== null) parts.push(strings.sunset.replace('%1$s', format.format(times.set)));
        sun.textContent = parts.join(' · ');
    };
    if (zonesMode) {
        clock.textContent = '';
    } else if (times.rise !== null || times.set !== null) {
        sun = line('');
        showSun(zoneFormat);
        line(strings.daylight.replace('%1$s', duration(times.daylight)));
    } else {
        line(times.daylight > 0 ? strings.polarDay : strings.polarNight);
    }
    const popup = L.popup({maxWidth: 270}).setLatLng(latlng).setContent(content).openOn(map);
    const tap = ++tapCount;
    const current = () => tap === tapCount && map.hasLayer(popup);
    locatePlace(latitude, longitude, strings.language).then(place => {
        if (current()) name.textContent = place || strings.openSea;
        if (current()) popup.update();
    });
    pointTimeZone(latitude, longitude).then(zone => {
        if (!zone || !current()) return;
        const local = new Intl.DateTimeFormat(strings.language, {
            hour: '2-digit', minute: '2-digit', hourCycle: strings.clock24 ? 'h23' : 'h12', timeZone: zone,
        });
        const localClock = document.createElement('div');
        localClock.textContent = strings.localTime.replace('%1$s', local.format(now)).replace('%2$s', offsetName(zone, now));
        clock.before(localClock);
        if (zonesMode) clock.textContent = zone.replace(/_/g, ' ');
        if (sun) showSun(local);
        popup.update();
    });
}

// The point's time zone from Open-Meteo, which also knows the nautical zones of the open sea.
async function pointTimeZone(latitude, longitude) {
    try {
        const response = await fetch('https://api.open-meteo.com/v1/forecast?timezone=auto&forecast_days=1&daily=sunrise'
            + `&latitude=${latitude.toFixed(3)}&longitude=${longitude.toFixed(3)}`);
        if (!response.ok) return null;
        const zone = (await response.json()).timezone;
        new Intl.DateTimeFormat('en', {timeZone: zone});
        return zone;
    } catch (error) {
        return null;
    }
}

// "UTC+1", "UTC−5", "UTC+5:30" for a zone at a time.
function offsetName(zone, time) {
    const parts = new Intl.DateTimeFormat('en', {timeZone: zone, timeZoneName: 'longOffset'}).formatToParts(time);
    const offset = parts.find(part => part.type === 'timeZoneName')?.value || 'GMT';
    const match = offset.match(/GMT([+-])(\d{2}):(\d{2})/);
    if (!match) return 'UTC';
    const hours = Number(match[2]);
    const sign = match[1] === '-' ? '−' : '+';
    return `UTC${sign}${hours}${match[3] === '00' ? '' : ':' + match[3]}`;
}

function coordinate(value, positive, negative) {
    return `${Math.abs(value).toLocaleString(strings.language, {maximumFractionDigits: 1, minimumFractionDigits: 1})}° ${value >= 0 ? positive : negative}`;
}

function update() {
    const now = Date.now();
    if (zonesMode) {
        placeZoneLabels();
        document.getElementById('subsolar').textContent = `UTC ${hourFormat.format(now)}`;
        return;
    }
    const sun = subsolarPoint(now);
    shade.sun = sun;
    shade.redraw();
    sunMarker.setLatLng(sun);
    placeZoneLabels();
    document.getElementById('subsolar').textContent = `${strings.sun}: ${coordinate(sun[0], strings.cardinals[0], strings.cardinals[2])}, `
        + `${coordinate(sun[1], strings.cardinals[1], strings.cardinals[3])} · ${timeFormat.format(now)}`;
}

function initialize(config) {
    strings = config;
    document.documentElement.lang = config.language;
    document.documentElement.classList.toggle('dark', config.dark);
    document.getElementById('map').setAttribute('aria-label', config.mapLabel);
    for (const key of ['day', 'twilight', 'night']) document.getElementById(key).textContent = config[key];
    timeFormat = new Intl.DateTimeFormat(config.language, {
        hour: '2-digit', minute: '2-digit', hourCycle: config.clock24 ? 'h23' : 'h12', timeZone: config.timeZone,
    });
    zoneFormat = new Intl.DateTimeFormat(config.language, {
        hour: '2-digit', minute: '2-digit', hourCycle: config.clock24 ? 'h23' : 'h12', timeZone: config.timeZone,
        timeZoneName: 'short',
    });
    const zoom = document.getElementById('map').clientWidth > 700 ? 2 : 1;
    map = createWeatherMap('map', [20, config.lon], zoom, {worldCopyJump: true, minZoom: 1});
    zonesMode = config.mode === 'zones';
    const cityPane = map.createPane('cityMarker');
    cityPane.style.zIndex = 450;
    if (!zonesMode) {
        shade = new NightShade({zIndex: 2, maxZoom: maximumMapZoom});
        shade.sun = subsolarPoint(Date.now());
        shade.addTo(map);
        sunMarker = L.marker(shade.sun, {
            pane: 'cityMarker', interactive: false, keyboard: false,
            icon: L.divIcon({className: 'sun-marker', html: '☀️', iconSize: [24, 24], iconAnchor: [12, 12]}),
        }).addTo(map);
    }
    L.circleMarker([config.lat, config.lon], {
        pane: 'cityMarker', radius: 6, color: '#fff', weight: 3, fillColor: '#273b6a', fillOpacity: 1, interactive: false,
    }).addTo(map);
    map.on('click', ({latlng}) => showPoint(latlng));
    hourFormat = new Intl.DateTimeFormat(config.language, {
        hour: '2-digit', minute: '2-digit', hourCycle: config.clock24 ? 'h23' : 'h12', timeZone: 'UTC',
    });
    if (zonesMode) {
        drawZones();
        map.on('moveend zoomend', placeZoneLabels);
        showZones();
        document.querySelector('.legend').style.display = 'none';
    }
    update();
    setInterval(update, 60000);
}
