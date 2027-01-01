'use strict';

// Where it is day, twilight and night now: the shade deepens with the Sun's depth below the horizon,
// from sunset (−0.833°) to the end of astronomical twilight (−18°).
let map;
let strings;
let shade;
let sunMarker;
let nadirMarker;
let timeFormat;
let zoneFormat;
let tapCount = 0;
// The time zone map shows zones only; the day and night map shows the Sun's light only.
let zonesMode = false;
let zoneLayer;
const zoneCopies = new Map();
let zoneLabels;
let hourFormat;
const clockMarkers = [];
// The offset, in hours, chosen in the strip above the time zone map and lit up on it; null for none.
let chosenOffset = null;
// Markers kept in the copy of the world in view, with their position there: see keepInView.
const worldMarkers = new Map();

const zoneColors = ['#7fa6d6', '#e0b25c', '#8cc084', '#d68f8f'];

// Whole-hour zones cycle through four colours, so neighbours always differ; the odd ones get their own.
function zoneColor(offset) {
    if (offset !== Math.round(offset)) return '#b48ad6';
    return zoneColors[((Math.round(offset) % 4) + 4) % 4];
}

// The offset a polygon's zone has now in hours, summer time included, or its standard one if the phone lacks the zone.
// Kept for the minute: hundreds of polygons share a few zones.
const offsetsNow = new Map();
let offsetsMinute;
function currentOffset(feature, now) {
    const minute = Math.floor(now / 60000);
    if (minute !== offsetsMinute) offsetsNow.clear();
    offsetsMinute = minute;
    const {tz, zone} = feature.properties;
    if (!offsetsNow.has(tz)) {
        let offset = zone;
        try {
            offset = offsetMinutes(tz, now) / 60;
        } catch (error) { }
        offsetsNow.set(tz, offset);
    }
    return offsetsNow.get(tz);
}

// The stretches of a latitude inside a polygon, from west to east, as pairs of longitudes.
function spansAt(feature, latitude) {
    const crossings = [];
    for (const ring of feature.geometry.coordinates) {
        for (let i = 1; i < ring.length; i++) {
            const [west, south] = ring[i - 1];
            const [east, north] = ring[i];
            if ((south > latitude) !== (north > latitude)) {
                crossings.push(west + (east - west) * (latitude - south) / (north - south));
            }
        }
    }
    crossings.sort((a, b) => a - b);
    return crossings.flatMap((west, i) => i % 2 ? [] : [[west, crossings[i + 1]]]);
}

function offsetLabel(hours) {
    if (hours === 0) return 'UTC';
    const whole = Math.floor(Math.abs(hours));
    const minutes = Math.round((Math.abs(hours) - whole) * 60);
    return `${hours < 0 ? '−' : '+'}${whole}${minutes ? ':' + String(minutes).padStart(2, '0') : ''} h`;
}

// Coloured by the offset in use now, like the labels.
function zoneStyle(feature) {
    const offset = currentOffset(feature, Date.now());
    const style = {color: '#273b6a', weight: .8, opacity: .5, fillColor: zoneColor(offset), fillOpacity: .3};
    if (chosenOffset === null) return style;
    return offset === chosenOffset ? {...style, weight: 2, opacity: 1, fillOpacity: .75}
        : {...style, opacity: .25, fillOpacity: .07};
}

function zoneName(offset) {
    return offset === 0 ? 'UTC' : 'UTC' + offsetLabel(offset).replace(' h', '');
}

// The strip goes round: after the furthest ahead of UTC comes the furthest behind. It holds the offsets several times
// and, once still, moves to the same place of the middle copy.
const stripCopies = 5;
let stripTimer;

function stripTurn() {
    const buttons = document.getElementById('zone-strip').children;
    return buttons[buttons.length / stripCopies].offsetLeft - buttons[0].offsetLeft;
}

function recenterStrip() {
    const strip = document.getElementById('zone-strip');
    const turn = stripTurn();
    const middle = strip.scrollLeft + strip.clientWidth / 2;
    const away = Math.floor(middle / turn) - Math.floor(stripCopies / 2);
    if (!away) return;
    // A swipe still gliding would undo the move: without overflow it stops.
    strip.style.overflowX = 'hidden';
    strip.scrollTo({left: strip.scrollLeft - away * turn, behavior: 'instant'});
    requestAnimationFrame(() => { strip.style.overflowX = ''; });
}

function keepStripGoing() {
    const strip = document.getElementById('zone-strip');
    let touched = false;
    const settle = () => {
        clearTimeout(stripTimer);
        stripTimer = setTimeout(() => { if (!touched) recenterStrip(); }, 150);
    };
    strip.addEventListener('touchstart', () => { touched = true; }, {passive: true});
    for (const end of ['touchend', 'touchcancel']) {
        strip.addEventListener(end, event => { touched = event.touches.length > 0; settle(); }, {passive: true});
    }
    strip.addEventListener('scroll', () => {
        // Swiped again and again without a pause: do not wait for the end of the copies.
        const end = strip.scrollWidth - strip.clientWidth;
        if (strip.scrollLeft < strip.clientWidth || strip.scrollLeft > end - strip.clientWidth) recenterStrip();
        settle();
    }, {passive: true});
}

// The strip of the offsets in use now, from the furthest behind UTC to the furthest ahead, with the time there.
function updateZoneStrip() {
    const strip = document.getElementById('zone-strip');
    const now = Date.now();
    const offsets = [...new Set(self.timeZones.features.map(feature => currentOffset(feature, now)))].sort((a, b) => a - b);
    // Made again only when a zone changes its offset, so a scroll under way is not disturbed.
    if (strip.dataset.offsets !== offsets.join()) {
        strip.dataset.offsets = offsets.join();
        if (!offsets.includes(chosenOffset)) chosenOffset = null;
        const copies = Array.from({length: stripCopies}, (_, copy) => offsets.map(offset => {
            const button = document.createElement('button');
            button.type = 'button';
            button.dataset.offset = offset;
            if (copy !== Math.floor(stripCopies / 2)) {
                button.setAttribute('aria-hidden', true);
                button.tabIndex = -1;
            }
            button.style.setProperty('--zone', zoneColor(offset));
            button.append(document.createElement('span'), document.createElement('b'));
            button.firstChild.textContent = zoneName(offset);
            button.addEventListener('click', () => chooseZone(offset === chosenOffset ? null : offset));
            return button;
        }));
        strip.replaceChildren(...copies.flat());
    }
    const here = offsetMinutes(strings.timeZone, now) / 60;
    for (const button of strip.children) {
        const offset = Number(button.dataset.offset);
        button.lastChild.innerHTML = hourFormat.format(new Date(now + offset * 3600000)) + dayMark(now, offset);
        button.setAttribute('aria-pressed', offset === chosenOffset);
        button.classList.toggle('here', offset === here);
    }
}

// Brings the nearest copy of an offset to the middle of the strip.
function centerInStrip(offset, behavior) {
    const strip = document.getElementById('zone-strip');
    // Now, or it would cut the scroll to the offset short.
    clearTimeout(stripTimer);
    recenterStrip();
    const targets = [...strip.children].filter(item => Number(item.dataset.offset) === offset)
        .map(button => button.offsetLeft - (strip.clientWidth - button.offsetWidth) / 2);
    if (!targets.length) return;
    const nearest = targets.reduce((best, left) => Math.abs(left - strip.scrollLeft) < Math.abs(best - strip.scrollLeft) ? left : best);
    strip.scrollTo({left: nearest, behavior});
}

// Light up the zones with an offset, moving the map to the largest of them; null goes back to all zones alike.
function chooseZone(offset) {
    chosenOffset = offset;
    update();
    if (offset !== null) {
        centerInStrip(offset, 'smooth');
        map.closePopup();
        const {latitude, longitude} = zoneCenter(offset);
        map.panTo(nearestCopy([latitude, longitude]));
    }
}

function restyleZones(zones) {
    zones.setStyle(zoneStyle);
    // The border of the chosen zone over those of its neighbours.
    if (chosenOffset === null) return;
    zones.eachLayer(layer => {
        if (currentOffset(layer.feature, Date.now()) === chosenOffset) layer.bringToFront();
    });
}

// Where to look for an offset: the middle of its widest stretch at the latitude in view or, if it has none there, at
// the nearest latitude where it has one.
function zoneCenter(offset) {
    const current = map.getCenter().lat;
    const features = self.timeZones.features.filter(feature => currentOffset(feature, Date.now()) === offset);
    for (let away = 0; away <= 170; away += .25) {
        for (const latitude of [current + away, current - away]) {
            const spans = features.flatMap(feature => spansAt(feature, latitude));
            if (!spans.length) continue;
            const [west, east] = spans.reduce((widest, span) => span[1] - span[0] > widest[1] - widest[0] ? span : widest);
            return {latitude, longitude: (west + east) / 2};
        }
    }
    return {latitude: current, longitude: offset * 15};
}

// The time zones, as countries and the sea keep them, coloured so that neighbours differ.
function drawZones() {
    zoneLayer = L.layerGroup();
    zoneLabels = L.layerGroup();
    // Above the zones, whose copies are added later.
    const pane = map.createPane('dateLine');
    pane.style.zIndex = 420;
    pane.style.pointerEvents = 'none';
    const renderer = L.svg({padding: .5, pane: 'dateLine'});
    // A pale line under the dashes, so they stand out over every zone's color.
    for (const style of [{color: '#fff', weight: 6, opacity: .8}, {color: '#c0392b', weight: 3.5, opacity: 1, dashArray: '12 8'}]) {
        const line = L.polyline(self.dateLine, {...style, renderer, pane: 'dateLine', lineCap: 'butt', interactive: false}).addTo(map);
        const follow = () => {
            const turn = Math.round((map.getCenter().lng - 180) / 360);
            if (line.turn === turn) return;
            line.turn = turn;
            line.setLatLngs(self.dateLine.map(([latitude, longitude]) => [latitude, longitude + 360 * turn]));
        };
        map.on('move', follow);
        follow();
    }
    coverViewWithZones();
}

// The zones end at the date line: draw them again beside it, for each copy of the world in view.
function coverViewWithZones() {
    const view = map.getBounds();
    const first = Math.floor((view.getWest() + 180) / 360);
    const last = Math.floor((view.getEast() + 180) / 360);
    for (const [turn, zones] of zoneCopies) {
        if (turn < first || turn > last) zoneLayer.removeLayer(zones);
    }
    for (let turn = first; turn <= last; turn++) {
        if (!zoneCopies.has(turn)) {
            zoneCopies.set(turn, L.geoJSON(self.timeZones, {
                interactive: false,
                attribution: '<a href="https://github.com/evansiroky/timezone-boundary-builder">timezone-boundary-builder</a>',
                style: zoneStyle,
                coordsToLatLng: ([longitude, latitude]) => L.latLng(latitude, longitude + 360 * turn),
            }));
        }
        const zones = zoneCopies.get(turn);
        if (zoneLayer.hasLayer(zones)) continue;
        zoneLayer.addLayer(zones);
        restyleZones(zones);
    }
}

// "+1" when it is already tomorrow in a zone and "−1" when still yesterday, against the selected place.
function dayMark(now, offset) {
    const there = Date.parse(new Date(now + offset * 3600000).toISOString().slice(0, 10));
    const here = Date.parse(new Intl.DateTimeFormat('en-CA', {timeZone: strings.timeZone}).format(now));
    const days = Math.round((there - here) / 86400000);
    return days === 0 ? '' : `<sup>${days > 0 ? '+' : '−'}${Math.abs(days)}</sup>`;
}

// One label per offset in view, on the largest piece of it, with the time there now.
function placeZoneLabels() {
    if (!map.hasLayer(zoneLayer)) return;
    zoneLabels.clearLayers();
    const now = Date.now();
    const view = map.getBounds();
    const pieces = new Map();
    for (const [turn, zones] of zoneCopies) {
        if (!zoneLayer.hasLayer(zones)) continue;
        zones.eachLayer(layer => {
            const bounds = layer.getBounds();
            if (!bounds.isValid() || !view.intersects(bounds)) return;
            const visible = L.latLngBounds(
                [Math.max(bounds.getSouth(), view.getSouth()), Math.max(bounds.getWest(), view.getWest())],
                [Math.min(bounds.getNorth(), view.getNorth()), Math.min(bounds.getEast(), view.getEast())]);
            const corner = map.latLngToContainerPoint(visible.getNorthWest());
            const opposite = map.latLngToContainerPoint(visible.getSouthEast());
            const offset = currentOffset(layer.feature, now);
            if (!pieces.has(offset)) pieces.set(offset, []);
            pieces.get(offset).push({
                feature: layer.feature, turn, corner, opposite, area: (opposite.x - corner.x) * (opposite.y - corner.y),
            });
        });
    }
    // The middle of the widest stretch of a piece at a height of the view, if a label fits there.
    const inside = ({feature, turn}, y) => {
        const latitude = map.containerPointToLatLng([0, y]).lat;
        let best = null;
        for (const [west, east] of spansAt(feature, latitude)) {
            const left = Math.max(0, map.latLngToContainerPoint([latitude, west + 360 * turn]).x);
            const right = Math.min(map.getSize().x, map.latLngToContainerPoint([latitude, east + 360 * turn]).x);
            if (right - left >= 40 && (!best || right - left > best.width)) best = {width: right - left, x: (left + right) / 2};
        }
        return best && L.point(best.x, y);
    };
    const placed = [];
    const occupied = clockMarkers.map(marker => map.latLngToContainerPoint(marker.getLatLng()));
    const free = point => !placed.some(other => Math.abs(other.x - point.x) < 74 && Math.abs(other.y - point.y) < 60)
        && !occupied.some(other => Math.abs(other.x - point.x) < 85 && Math.abs(other.y - 15 - point.y) < 45);
    const here = offsetMinutes(strings.timeZone, now);
    // Biggest zones first. Each label tries the middle of its zone's largest pieces, then higher and lower in
    // them, so that narrow neighbouring zones, like the ocean strips, each get a label at a different height.
    const ordered = [...pieces].map(([offset, list]) => [offset, list.sort((a, b) => b.area - a.area)])
        .sort((a, b) => (b[0] === chosenOffset) - (a[0] === chosenOffset) || b[1][0].area - a[1][0].area);
    for (const [offset, list] of ordered) {
        let spot = null;
        for (const piece of list.slice(0, 6)) {
            if (piece.opposite.x - piece.corner.x < 40 || piece.opposite.y - piece.corner.y < 30) continue;
            for (const fraction of [.5, .35, .65, .2, .8, .1, .9]) {
                const y = piece.corner.y + (piece.opposite.y - piece.corner.y) * fraction;
                const point = y < 24 || y > map.getSize().y - 24 ? null : inside(piece, y);
                if (!point || !free(point)) continue;
                spot = point;
                break;
            }
            if (spot) break;
        }
        // The chosen zone has its label even when it is small, above it so as not to hide it.
        if (!spot && offset === chosenOffset) {
            const {corner, opposite} = list[0];
            spot = L.point((corner.x + opposite.x) / 2, Math.max(30, corner.y - 32));
        }
        if (!spot) continue;
        placed.push(spot);
        const center = map.containerPointToLatLng(spot);
        const hour = hourFormat.format(new Date(now + offset * 3600000)) + dayMark(now, offset);
        // The zone, the time there and how far it is from the selected place ("=" when it is the same).
        const away = Math.round(offset * 60) - here;
        L.marker(center, {
            interactive: false, keyboard: false, opacity: chosenOffset === null || offset === chosenOffset ? 1 : .45,
            icon: L.divIcon({className: 'zone-label', html: `<span style="--zone:${zoneColor(offset)}"><i>${zoneName(offset)}</i>`
                    + `${hour}<em>${away === 0 ? '=' : hoursText(away)}</em></span>`,
                iconSize: [72, 56], iconAnchor: [36, 28]}),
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
        return this.drawTile(tile, coords);
    },

    // Repaint the tiles already on the map. Not Leaflet's redraw(): between whole zoom levels it lays the tiles
    // out at the fractional zoom, where they no longer fit the world and the shade breaks at the date line.
    setSun(sun) {
        this.sun = sun;
        for (const {el, coords} of Object.values(this._tiles)) this.drawTile(el, coords);
        return this;
    },

    drawTile(tile, coords) {
        const size = this.getTileSize();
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

// Find the two boundaries of the tapped point's civil date, including days with offset changes.
function civilDayBounds(now, zone) {
    const format = new Intl.DateTimeFormat('sv-SE', {
        timeZone: zone, year: 'numeric', month: '2-digit', day: '2-digit',
    });
    const date = format.format(now);
    const search = (low, high, reached) => {
        while (high - low > 1) {
            const middle = Math.floor((low + high) / 2);
            if (reached(format.format(middle))) high = middle;
            else low = middle;
        }
        return high;
    };
    const margin = 36 * 3600000;
    return [
        search(now - margin, now, value => value >= date),
        search(now, now + margin, value => value > date),
    ];
}

function sunTimes(start, end, latitude, longitude) {
    const step = 120000;
    let rise = null;
    let set = null;
    let daylight = 0;
    let previous = elevationAt(start, latitude, longitude) + 0.833;
    for (let cursor = start; cursor < end;) {
        const time = Math.min(cursor + step, end);
        const value = elevationAt(time, latitude, longitude) + 0.833;
        if ((previous > 0) !== (value > 0)) {
            const crossing = time - (time - cursor) * value / (value - previous);
            if (value > 0) {
                rise ??= crossing;
                daylight += time - crossing;
            } else {
                set ??= crossing;
                daylight += crossing - cursor;
            }
        } else if (value > 0) {
            daylight += time - cursor;
        }
        previous = value;
        cursor = time;
    }
    return {rise, set, daylight};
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

function showPoint(latlng, savedPlace = null) {
    const latitude = latlng.lat;
    const longitude = ((latlng.lng + 180) % 360 + 360) % 360 - 180;
    const now = Date.now();
    const elevation = elevationAt(now, latitude, longitude);
    const solar = new Date(now + longitude / 360 * 86400000);
    const solarClock = `${String(solar.getUTCHours()).padStart(2, '0')}:${String(solar.getUTCMinutes()).padStart(2, '0')}`;
    const content = document.createElement('div');
    const line = (text, bold) => {
        const element = document.createElement('div');
        element.textContent = text;
        if (bold) element.style.fontWeight = '600';
        content.append(element);
        return element;
    };
    const name = line(savedPlace ? savedPlace.name : strings.locating, true);
    name.style.fontSize = '15px';
    if (!zonesMode) line(skyState(elevation), true);
    line(`${coordinate(latitude, strings.cardinals[0], strings.cardinals[2])}, ${coordinate(longitude, strings.cardinals[1], strings.cardinals[3])}`);
    const clock = line(strings.solarTime.replace('%1$s', solarClock));
    const sun = zonesMode ? null : line('');
    const daylight = zonesMode ? null : line('');
    const showSun = (start, end, format) => {
        const times = sunTimes(start, end, latitude, longitude);
        const parts = [];
        if (times.rise !== null) parts.push(strings.sunrise.replace('%1$s', format.format(times.rise)));
        if (times.set !== null) parts.push(strings.sunset.replace('%1$s', format.format(times.set)));
        sun.textContent = parts.join(' · ');
        daylight.textContent = parts.length ? strings.daylight.replace('%1$s', duration(times.daylight))
            : times.daylight > 0 ? strings.polarDay : strings.polarNight;
    };
    if (zonesMode) {
        clock.textContent = '';
    } else {
        const day = 86400000;
        const shift = longitude / 360 * day;
        const start = Math.floor((now + shift) / day) * day - shift;
        showSun(start, start + day, zoneFormat);
    }
    const popup = L.popup({maxWidth: 270}).setLatLng(latlng).setContent(content).openOn(map);
    const tap = ++tapCount;
    const current = () => tap === tapCount && map.hasLayer(popup);
    if (!savedPlace) locatePlace(latitude, longitude, strings.language).then(place => {
        if (current()) name.textContent = place || strings.openSea;
        if (current()) popup.update();
    });
    const zoneLookup = savedPlace ? Promise.resolve(savedPlace.timezone) : pointTimeZone(latitude, longitude);
    zoneLookup.then(zone => {
        if (!zone || !current()) return;
        const local = new Intl.DateTimeFormat(strings.language, {
            hour: '2-digit', minute: '2-digit', hourCycle: strings.clock24 ? 'h23' : 'h12', timeZone: zone,
        });
        if (zonesMode) {
            // The time zone map: the zone, the time there and how far it is from the selected place.
            const here = offsetMinutes(strings.timeZone, now);
            const there = offsetMinutes(zone, now);
            const zoneLine = document.createElement('div');
            zoneLine.textContent = strings.zoneName.replace('%1$s', `${zone.replace(/_/g, ' ')} · ${offsetName(zone, now)}`);
            const timeLine = document.createElement('div');
            timeLine.style.fontWeight = '600';
            const days = dayDifference(now, zone);
            timeLine.textContent = strings.zoneLocalTime.replace('%1$s', local.format(now))
                + (days > 0 ? ` · ${strings.nextDay}` : days < 0 ? ` · ${strings.previousDay}` : '');
            const differenceLine = document.createElement('div');
            const minutes = there - here;
            differenceLine.textContent = minutes === 0 ? strings.zoneSame.replace('%1$s', strings.place || '')
                : strings.zoneDifference.replace('%1$s', hoursText(minutes)).replace('%2$s', strings.place || '');
            name.after(zoneLine, timeLine, differenceLine);
            clock.textContent = '';
            popup.update();
            return;
        }
        const localClock = document.createElement('div');
        localClock.textContent = strings.localTime.replace('%1$s', local.format(now)).replace('%2$s', offsetName(zone, now));
        clock.before(localClock);
        if (sun) {
            const [start, end] = civilDayBounds(now, zone);
            showSun(start, end, local);
        }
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

// A zone's offset from UTC at a time, in minutes.
function offsetMinutes(zone, time) {
    const parts = new Intl.DateTimeFormat('en', {timeZone: zone, timeZoneName: 'longOffset'}).formatToParts(time);
    const match = (parts.find(part => part.type === 'timeZoneName')?.value || '').match(/GMT([+-])(\d{2}):(\d{2})/);
    if (!match) return 0;
    const minutes = Number(match[2]) * 60 + Number(match[3]);
    return match[1] === '-' ? -minutes : minutes;
}

// Whether it is already tomorrow (1) or still yesterday (−1) in a zone, against the selected place.
function dayDifference(time, zone) {
    const day = name => Date.parse(new Intl.DateTimeFormat('en-CA', {timeZone: name}).format(time));
    return Math.round((day(zone) - day(strings.timeZone)) / 86400000);
}

// "+8 h", "−5 h 30 min".
function hoursText(minutes) {
    const size = Math.abs(minutes);
    const text = size % 60 === 0 ? `${size / 60} h` : `${Math.floor(size / 60)} h ${size % 60} min`;
    return `${minutes < 0 ? '−' : '+'}${text}`;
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
        updateZoneStrip();
        zoneLayer.eachLayer(restyleZones);
        placeZoneLabels();
        // UTC on the left; the selected place's zone and time on the right.
        const bar = document.getElementById('subsolar');
        bar.classList.add('zone-bar');
        const utc = document.createElement('span');
        utc.textContent = `UTC ${hourFormat.format(now)}`;
        const local = document.createElement('span');
        const placeClock = new Intl.DateTimeFormat(strings.language, {
            hour: '2-digit', minute: '2-digit', hourCycle: strings.clock24 ? 'h23' : 'h12', timeZone: strings.timeZone,
        });
        local.textContent = `${strings.place ? strings.place + ' · ' : ''}${offsetName(strings.timeZone, now)} `;
        const time = document.createElement('b');
        time.textContent = placeClock.format(now);
        local.append(time);
        bar.replaceChildren(utc, local);
        return;
    }
    const sun = subsolarPoint(now);
    shade.setSun(sun);
    const nadir = antipode(sun);
    keepInView(sunMarker, sun);
    keepInView(nadirMarker, nadir);
    document.getElementById('subsolar').textContent = `${strings.sun}: ${point(sun)} · ${strings.nadir}: ${point(nadir)}`
        + ` · ${timeFormat.format(now)}`;
}

// The polar circles, the tropics and the equator, from the Earth's axial tilt, named at the left of the view.
const tilt = 23.44;
function drawParallels() {
    const latitudes = [90 - tilt, tilt, 0, -tilt, -(90 - tilt)];
    const labels = latitudes.map((latitude, index) => {
        const line = [[latitude, -36000], [latitude, 36000]];
        const dash = index === 2 ? null : '6 5';
        // A pale halo under each line, so it shows over the dark night shade as well as over daylight.
        L.polyline(line, {color: '#fff', weight: 4, opacity: .55, dashArray: dash, interactive: false}).addTo(map);
        L.polyline(line, {
            color: index === 2 ? '#c0392b' : '#24365e', weight: index === 2 ? 1.8 : 1.5, opacity: 1,
            dashArray: dash, interactive: false,
        }).addTo(map);
        return L.marker([latitude, 0], {
            interactive: false, keyboard: false,
            icon: L.divIcon({className: 'parallel-label', html: `<span>${strings.parallels[index]}</span>`,
                iconSize: [0, 0], iconAnchor: [0, 0]}),
        }).addTo(map);
    });
    const place = () => labels.forEach((label, index) => {
        const y = map.latLngToContainerPoint([latitudes[index], 0]).y;
        label.setLatLng(map.containerPointToLatLng([8, y]));
    });
    map.on('move zoom', place);
    place();
}

// The same point in the copy of the world nearest to the middle of the view, so it also shows across the date line.
function nearestCopy([latitude, longitude]) {
    return [latitude, longitude + 360 * Math.round((map.getCenter().lng - longitude) / 360)];
}

function keepInView(marker, position) {
    worldMarkers.set(marker, position);
    const nearest = L.latLng(nearestCopy(position));
    if (!marker.getLatLng().equals(nearest)) marker.setLatLng(nearest);
}

// Leaflet draws lines and areas a little beyond the view and again only when the finger lifts: do it as soon as a
// drag reaches the end of what is drawn. Not while pinching, when they are only scaled until the end.
function drawLinesInView() {
    const view = L.bounds(map.containerPointToLayerPoint([0, 0]), map.containerPointToLayerPoint(map.getSize()));
    map.eachLayer(layer => {
        if (!(layer instanceof L.Renderer) || !layer._bounds || layer._zoom !== map.getZoom()) return;
        if (!layer._bounds.contains(view)) layer._update();
    });
}

// Where it is solar midnight: the point opposite the Sun's.
function antipode([latitude, longitude]) {
    return [-latitude, longitude > 0 ? longitude - 180 : longitude + 180];
}

function point([latitude, longitude]) {
    return `${coordinate(latitude, strings.cardinals[0], strings.cardinals[2])}, `
        + coordinate(longitude, strings.cardinals[1], strings.cardinals[3]);
}

function initialize(config) {
    strings = config;
    document.documentElement.lang = config.language;
    document.documentElement.classList.toggle('dark', config.dark);
    applyMapStyle(config);
    document.getElementById('map').setAttribute('aria-label', config.mapLabel);
    for (const key of ['day', 'twilight', 'night']) document.getElementById(key).textContent = config[key];
    timeFormat = new Intl.DateTimeFormat(config.language, {
        hour: '2-digit', minute: '2-digit', hourCycle: config.clock24 ? 'h23' : 'h12', timeZone: config.timeZone,
    });
    zoneFormat = new Intl.DateTimeFormat(config.language, {
        hour: '2-digit', minute: '2-digit', hourCycle: config.clock24 ? 'h23' : 'h12', timeZone: config.timeZone,
        timeZoneName: 'short',
    });
    hourFormat = new Intl.DateTimeFormat(config.language, {
        hour: '2-digit', minute: '2-digit', hourCycle: config.clock24 ? 'h23' : 'h12', timeZone: 'UTC',
    });
    zonesMode = config.mode === 'zones';
    if (zonesMode) {
        // Before the map, which takes the height left by the strip.
        const strip = document.getElementById('zone-strip');
        strip.hidden = false;
        strip.setAttribute('aria-label', config.zoneStrip);
        updateZoneStrip();
        centerInStrip(offsetMinutes(config.timeZone, Date.now()) / 60, 'instant');
        recenterStrip();
        keepStripGoing();
    }
    const zoom = document.getElementById('map').clientWidth > 700 ? 2 : 1;
    // The world repeats without end, instead of worldCopyJump: that moves the view to another copy in the middle of
    // a drag, where nothing is drawn yet. The map also loads, and draws beyond its edges, while the finger moves it.
    map = createWeatherMap('map', [20, config.lon], zoom, {
        minZoom: 1, zoomSnap: .25, loadWhileMoving: true, renderer: L.svg({padding: .5}),
    });
    map.on('move', drawLinesInView);
    // The time zones open one step closer, around the place, where the labels have room.
    fillWorldVertically(map, zonesMode ? {center: [config.lat, config.lon], extraZoom: 1} : null);
    const cityPane = map.createPane('cityMarker');
    cityPane.style.zIndex = 450;
    if (!zonesMode) {
        shade = new NightShade({zIndex: 2, maxZoom: maximumMapZoom, updateWhenIdle: false});
        shade.sun = subsolarPoint(Date.now());
        shade.addTo(map);
        sunMarker = L.marker(shade.sun, {
            pane: 'cityMarker', interactive: false, keyboard: false,
            icon: L.divIcon({className: 'sun-marker', html: '☀️', iconSize: [24, 24], iconAnchor: [12, 12]}),
        }).addTo(map);
        drawParallels();
        nadirMarker = L.marker(antipode(shade.sun), {
            pane: 'cityMarker', interactive: false, keyboard: false,
            icon: L.divIcon({className: 'nadir-marker', html: '', iconSize: [18, 18], iconAnchor: [9, 9]}),
        }).addTo(map);
    }
    if (zonesMode) {
        const clockPane = map.createPane('clockMarkers');
        clockPane.style.zIndex = 625;
        const chosen = {name: config.place, timezone: config.timeZone, latitude: config.lat, longitude: config.lon};
        const positions = [[chosen.latitude, chosen.longitude]];
        const addClock = (place, selected) => {
            if (!Number.isFinite(place.latitude) || !Number.isFinite(place.longitude) || !place.name || !place.timezone) return;
            try {
                new Intl.DateTimeFormat(config.language, {timeZone: place.timezone});
            } catch (error) {
                return;
            }
            const position = [place.latitude, place.longitude];
            const label = document.createElement('span');
            label.textContent = place.name;
            const marker = L.circleMarker(position, {
                pane: 'clockMarkers', bubblingMouseEvents: false, radius: selected ? 8 : 7, color: '#fff', weight: 2.5,
                fillColor: selected ? '#273b6a' : '#c53b50', fillOpacity: 1,
            }).addTo(map);
            marker.bindTooltip(label, {permanent: true, direction: 'top', offset: [0, -6], className: 'clock-place-label'});
            marker.on('click', event => showPoint(event.latlng, place));
            clockMarkers.push(marker);
            keepInView(marker, position);
            positions.push(position);
        };
        addClock(chosen, true);
        for (const place of config.clockPlaces || []) {
            if (!place || !Number.isFinite(place.latitude) || !Number.isFinite(place.longitude)) continue;
            const samePlace = config.clockPlaceId && place.id ? config.clockPlaceId === place.id
                : map.distance([config.lat, config.lon], [place.latitude, place.longitude]) < 5000;
            if (!samePlace) addClock(place, false);
        }
        if (positions.some(position => !map.getBounds().contains(position))) {
            map.fitBounds(L.latLngBounds(positions), {padding: [35, 35], maxZoom: map.getZoom()});
        }
    } else {
        keepInView(L.circleMarker([config.lat, config.lon], {
            pane: 'cityMarker', radius: 6, color: '#fff', weight: 3, fillColor: '#273b6a', fillOpacity: 1, interactive: false,
        }).addTo(map), [config.lat, config.lon]);
    }
    map.on('move', () => worldMarkers.forEach((position, marker) => keepInView(marker, position)));
    map.on('click', ({latlng}) => showPoint(latlng));
    if (zonesMode) {
        drawZones();
        map.on('move', coverViewWithZones);
        map.on('moveend zoomend', placeZoneLabels);
        showZones();
        document.querySelector('.legend').style.display = 'none';
    }
    // On the minute, so that every clock on the page changes together.
    const tick = () => {
        update();
        setTimeout(tick, 60000 - Date.now() % 60000);
    };
    tick();
}
