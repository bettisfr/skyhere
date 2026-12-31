/* Radar data © Radar-DPC, CC BY-SA 4.0. The colorized overlay uses the same licence. */
'use strict';

const mapElement = document.getElementById('map');
const statusElement = document.getElementById('status');
const timeline = document.getElementById('timeline');
const play = document.getElementById('play');
const label = document.getElementById('label');
const frame = document.getElementById('frame');
const lightningToggle = document.getElementById('lightning');
const lightningFrames = new Map();
const radarRoot = 'https://s3-prod-dpc-radar-webp-cache.s3.eu-south-1.amazonaws.com/SRI';
const intensity = [
    {min: 0.4, label: '< 2', rgb: [62, 151, 224]},
    {min: 2, label: '2–10', rgb: [20, 150, 105]},
    {min: 10, label: '10–25', rgb: [240, 194, 37]},
    {min: 25, label: '25–50', rgb: [230, 95, 41]},
    {min: 50, label: '≥ 50', rgb: [156, 47, 139]},
];
const color = Array.from({length: 256}, (_, red) => {
    const mmPerHour = red * 100 / 255;
    return intensity.reduce((current, level) => mmPerHour >= level.min ? level.rgb : current, null);
});

let strings, map, radar, displayedRadar, displayedIndex, displayedTime, latest, interval, timeFormat, dayFormat, frameCount;
let rainViewerFrames;
let lightningLayer, lightningIcon;
let playTimer, seekTimer, finishTransition, playing = false;

function status(message) {
    statusElement.textContent = message;
    statusElement.hidden = !message;
}

/** Tiles repainted pixel by pixel by `recolor`, on a canvas of the size given by `canvasSize`. */
const RecoloredTiles = L.TileLayer.extend({
    createTile(coords, done) {
        const tile = document.createElement('canvas');
        const raw = new Image();
        raw.crossOrigin = 'anonymous';
        raw.onload = () => {
            try {
                const size = this.canvasSize(raw);
                tile.width = size.x;
                tile.height = size.y;
                const context = tile.getContext('2d', {willReadFrequently: true});
                context.drawImage(raw, 0, 0, tile.width, tile.height);
                const image = context.getImageData(0, 0, tile.width, tile.height);
                this.recolor(image.data);
                context.putImageData(image, 0, 0);
                done(null, tile);
            } catch (error) {
                done(error, tile);
            }
        };
        raw.onerror = () => done(new Error('Radar tile unavailable'), tile);
        raw.src = this.getTileUrl(coords);
        return tile;
    },
});

const RadarTiles = RecoloredTiles.extend({
    canvasSize() {
        return this.getTileSize();
    },
    recolor(rgba) {
        for (let i = 0; i < rgba.length; i += 4) {
            const category = color[rgba[i]];
            if (!category || rgba[i + 3] === 0) {
                rgba[i + 3] = 0;
                continue;
            }
            [rgba[i], rgba[i + 1], rgba[i + 2]] = category;
            rgba[i + 3] = 165;
        }
    },
});

/** RainViewer's tiles with snow in violet: its own light blues are easily taken for rain. */
const RainViewerTiles = RecoloredTiles.extend({
    // The original size: enlarging first would mix the colours that tell snow from rain.
    canvasSize(raw) {
        return {x: raw.naturalWidth, y: raw.naturalHeight};
    },
    recolor(rgba) {
        for (let i = 0; i < rgba.length; i += 4) {
            // In Universal Blue all snow colours, and no rain ones, have full blue and less than full red.
            if (rgba[i + 3] === 0 || rgba[i + 2] !== 255 || rgba[i] === 255) continue;
            [rgba[i], rgba[i + 1], rgba[i + 2]] = snowColor[rgba[i]];
        }
    },
});

function initialize(config) {
    strings = config;
    frameCount = config.frameCount;
    timeline.max = Math.max(0, frameCount - 1);
    updateFrameTicks(timeline, frameCount);
    document.documentElement.lang = config.language;
    document.documentElement.classList.toggle('dark', config.dark);
    applyMapStyle(config);
    label.textContent = config.observed;
    document.getElementById('lightning-label').textContent = config.lightning;
    document.getElementById('latest').textContent = config.latest;
    mapElement.setAttribute('aria-label', config.mapLabel);
    timeline.setAttribute('aria-label', config.timelineLabel);
    setPlaying(false);
    status(config.loading);
    timeFormat = new Intl.DateTimeFormat(config.language, {
        hour: '2-digit', minute: '2-digit', hourCycle: config.clock24 ? 'h23' : 'h12', timeZone: config.timeZone,
    });
    dayFormat = new Intl.DateTimeFormat(config.language, {day: 'numeric', month: 'short', timeZone: config.timeZone});
    map = createWeatherMap(mapElement, [config.lat, config.lon], config.international ? 7 : 9);
    const lightningPane = map.createPane('lightningPane');
    lightningPane.style.zIndex = 430;
    lightningPane.style.pointerEvents = 'none';
    lightningIcon = L.divIcon({
        className: 'lightning-strike', html: '<span></span>', iconSize: [14, 16], iconAnchor: [7, 8],
    });
    lightningLayer = L.layerGroup().addTo(map);
    L.circleMarker([config.lat, config.lon], {
        radius: 7, color: '#fff', weight: 3, fillColor: '#273b6a', fillOpacity: 1,
        className: 'city-marker', interactive: false,
    }).addTo(map);
    map.on('movestart zoomstart', () => { if (finishTransition) finishTransition(); });
    map.on('moveend', renderLightning);
    const providers = document.getElementById('providers');
    providers.hidden = config.international;
    providers.setAttribute('aria-label', config.providerLabel);
    selectProvider(config.international);
}

const dpcAttribution = '<a href="https://mappe.protezionecivile.gov.it/it/mappe-e-dashboard-rischi/piattaforma-radar/">Radar-DPC</a> · <a href="https://creativecommons.org/licenses/by-sa/4.0/">CC BY-SA 4.0</a>';
const rainViewerAttribution = '<a href="https://www.rainviewer.com/">RainViewer</a>';
// RainViewer Universal Blue (scheme 2), sampled from the official rain color table.
const reflectivity = [
    ['0', '#827b6949'], ['15', '#88ddee'], ['25', '#0077aa'], ['35', '#ffee00'],
    ['45', '#ff4400'], ['55', '#ffaaff'], ['65', '#ffffff'],
];
// Snow, where RainViewer estimates it: the red of its original colour, which falls as dBZ rise, and ours.
const snowReflectivity = [
    {dbz: '0', red: 199, rgb: [232, 214, 247]}, {dbz: '15', red: 159, rgb: [205, 160, 236]},
    {dbz: '25', red: 95, rgb: [165, 100, 215]}, {dbz: '35', red: 63, rgb: [122, 48, 180]},
    {dbz: '45', red: 31, rgb: [78, 16, 125]},
];
const snowColor = Array.from({length: 256}, (_, red) => {
    const next = snowReflectivity.findIndex(level => red >= level.red);
    if (next === 0) return snowReflectivity[0].rgb;
    if (next < 0) return snowReflectivity[snowReflectivity.length - 1].rgb;
    const from = snowReflectivity[next - 1], to = snowReflectivity[next];
    const share = (from.red - red) / (from.red - to.red);
    return from.rgb.map((value, channel) => Math.round(value + (to.rgb[channel] - value) * share));
});
const providerErrors = new Map();
let international, comparisonTime;

function selectProvider(useRainViewer) {
    if (international === useRainViewer) return;
    if (international !== undefined) {
        map.attributionControl.removeAttribution(international ? rainViewerAttribution : dpcAttribution);
    }
    setPlaying(false);
    clearTimeout(seekTimer);
    comparisonTime = displayedTime ?? comparisonTime;
    const pending = radar;
    radar = undefined;
    if (pending && pending !== displayedRadar) pending.remove();
    displayedRadar?.remove();
    displayedRadar = displayedIndex = displayedTime = undefined;
    frame.textContent = '';
    timeline.removeAttribute('aria-valuetext');
    document.getElementById('map-updated').hidden = true;
    international = useRainViewer;
    lightningToggle.parentElement.hidden = international;
    renderLightning();
    map.attributionControl.addAttribution(international ? rainViewerAttribution : dpcAttribution);

    showLegend('legend', international ? strings.rain : 'mm/h', international ? reflectivity
        : intensity.map(level => [level.label, 'rgb(' + level.rgb.join(',') + ')']));
    showLegend('snow-legend', strings.snow,
        snowReflectivity.map(level => [level.dbz, 'rgb(' + level.rgb.join(',') + ')']));
    document.getElementById('snow-legend').hidden = !international;
    showProviderTimeline();
}

function showLegend(id, title, entries) {
    const legend = document.getElementById(id);
    legend.textContent = title;
    for (const [value, color] of entries) {
        const entry = document.createElement('span');
        const swatch = document.createElement('span');
        entry.className = 'key';
        swatch.className = 'swatch';
        swatch.classList.toggle('swatch-white', color === '#ffffff');
        swatch.style.backgroundColor = color;
        entry.append(swatch, document.createTextNode(value));
        legend.append(entry);
    }
}

function frameTimeAt(index) {
    return international ? rainViewerFrames[index].time : latest - (frameCount - 1 - index) * interval;
}

function showProviderTimeline() {
    frameCount = international ? rainViewerFrames?.length ?? 0 : latest === undefined ? 0 : strings.frameCount;
    timeline.max = Math.max(0, frameCount - 1);
    updateFrameTicks(timeline, frameCount);
    timeline.disabled = play.disabled = frameCount < 2;
    const minutes = frameCount > 1 ? Math.round((frameTimeAt(frameCount - 1) - frameTimeAt(0)) / 60000) : 0;
    document.getElementById('history').textContent = minutes ? '−' + minutes + ' min' : '';
    if (!frameCount) {
        status(providerErrors.get(international) ?? strings.loading);
        return;
    }
    let index = frameCount - 1;
    if (comparisonTime !== undefined) {
        for (let candidate = index - 1; candidate >= 0; candidate--) {
            if (Math.abs(frameTimeAt(candidate) - comparisonTime) < Math.abs(frameTimeAt(index) - comparisonTime)) {
                index = candidate;
            }
        }
        comparisonTime = undefined;
    }
    showFrame(index);
}

function setRadarTime(time, step) {
    latest = time;
    interval = step;
    if (!international) showProviderTimeline();
}

function setRainViewerFrames(frames) {
    rainViewerFrames = frames;
    if (international) showProviderTimeline();
}

function setRadarError(useRainViewer, message) {
    providerErrors.set(useRainViewer, message);
    if (useRainViewer === international && !frameCount) status(message);
}

/** The time of a frame, with its date unless it is of today. */
function frameLabel(at) {
    const day = dayFormat.format(at), time = timeFormat.format(at);
    return day === dayFormat.format(new Date()) ? time : day + ', ' + time;
}

function showFrame(index) {
    if (finishTransition) finishTransition();
    timeline.value = index;
    const internationalFrame = international ? rainViewerFrames[index] : null;
    const at = new Date(frameTimeAt(index));
    const frameTime = frameLabel(at);
    timeline.setAttribute('aria-valuetext', frameTime);
    if (radar && radar !== displayedRadar) radar.remove();
    const options = {
        maxZoom: maximumMapZoom, maxNativeZoom: 7, noWrap: true, keepBuffer: 1, zIndex: 2, opacity: 0,
    };
    // RainViewer serves zoom 7 at most: its 512-pixel tiles, drawn one zoom level up, give twice the detail
    // of 256-pixel ones, and its smoothing softens what is enlarged beyond that.
    const internationalOptions = {...options, tileSize: 512, zoomOffset: -1, minNativeZoom: 1, maxNativeZoom: 8};
    const utc = at.toISOString();
    const folder = `${utc.slice(0, 10).replace(/-/g, '/')}/${utc.slice(11, 16).replace(':', '')}`;
    const layer = internationalFrame ? new RainViewerTiles(internationalFrame.tiles, internationalOptions)
        : new RadarTiles(`${radarRoot}/${folder}/{z}/{x}/{y}/sri.webp`, options);
    radar = layer;
    if (!playing || !displayedRadar) status(strings.loading);
    const available = new Set();
    layer.on('tileload', event => available.add(event.tile));
    layer.on('tileunload', event => available.delete(event.tile));
    layer.on('load', () => {
        if (layer !== radar) return;
        if (layer === displayedRadar) {
            status(available.size ? '' : strings.noTiles);
            return;
        }
        if (finishTransition) return;
        const display = () => {
            if (displayedRadar) displayedRadar.remove();
            displayedRadar = layer;
            displayedIndex = index;
            displayedTime = at.getTime();
            layer.setOpacity(1);
            frame.textContent = frameTime;
            renderLightning();
            if (available.size && document.getElementById('map-updated').hidden) showMapUpdate(strings);
            status(available.size ? '' : strings.noTiles);
            if (playing) {
                clearTimeout(playTimer);
                playTimer = setTimeout(advance, 540);
            }
        };
        if (playing && displayedIndex + 1 === index && available.size) {
            clearTimeout(playTimer);
            blendFrames(displayedRadar, layer, display);
        } else {
            display();
        }
    });
    layer.addTo(map);
}

function setLightningFrame(time, encoded) {
    // Radar-DPC Blitz v2 uses big-endian coordinates with 18 bits per axis.
    const raw = atob(encoded);
    if (raw.length < 3 || raw.charCodeAt(0) !== 2) return;
    const uint16 = offset => raw.charCodeAt(offset) * 256 + raw.charCodeAt(offset + 1);
    const count = uint16(1);
    const points = [];
    let offset = 3;
    for (let i = 0; i < count; i++) {
        if (offset + 6 > raw.length) return;
        const high = raw.charCodeAt(offset + 4);
        const longitude = (uint16(offset) + ((high >> 6) & 3) * 65536) * 360 / 262144 - 180;
        const latitude = (uint16(offset + 2) + ((high >> 4) & 3) * 65536) * 180 / 262144 - 90;
        points.push([latitude, longitude]);
        offset += raw.charCodeAt(offset + 5) === 255 ? 8 : 6;
        if (offset > raw.length) return;
    }
    lightningFrames.set(time, points);
    if (time <= displayedTime && displayedTime - time < strings.lightningMaxAge) renderLightning();
}

function renderLightning() {
    lightningLayer.clearLayers();
    if (international || !lightningToggle.checked || displayedTime === undefined) return;
    const bounds = map.getBounds().pad(0.1);
    // Draw older observations first so recent ones remain visible over them.
    const times = [...lightningFrames.keys()].sort((a, b) => a - b);
    for (const time of times) {
        const age = displayedTime - time;
        if (age < 0 || age >= strings.lightningMaxAge) continue;
        const opacity = 1 - age / strings.lightningMaxAge;
        for (const point of lightningFrames.get(time)) {
            if (!bounds.contains(point)) continue;
            L.marker(point, {
                pane: 'lightningPane', icon: lightningIcon, opacity, interactive: false, keyboard: false,
            }).addTo(lightningLayer);
        }
    }
}

function setPlaying(active) {
    playing = active;
    clearTimeout(playTimer);
    play.textContent = active ? 'Ⅱ' : '▶';
    if (strings) play.setAttribute('aria-label', active ? strings.pause : strings.play);
    if (active) {
        clearTimeout(seekTimer);
        advance();
    } else if (finishTransition) {
        finishTransition();
    }
}

function advance() {
    showFrame((Number(timeline.value) + 1) % frameCount);
    playTimer = setTimeout(advance, 2800);
}

function blendFrames(previous, next, display) {
    let animation;
    let started;
    finishTransition = () => {
        cancelAnimationFrame(animation);
        finishTransition = null;
        display();
    };
    function draw(now) {
        if (started === undefined) started = now;
        const progress = Math.min(1, (now - started) / 210);
        if (progress === 1) {
            finishTransition();
            return;
        }
        previous.setOpacity(1 - progress);
        next.setOpacity(progress);
        animation = requestAnimationFrame(draw);
    }
    animation = requestAnimationFrame(draw);
}

timeline.addEventListener('input', () => {
    if (playing) setPlaying(false);
    clearTimeout(seekTimer);
    seekTimer = setTimeout(() => showFrame(Number(timeline.value)), 120);
});
play.addEventListener('click', () => setPlaying(!playing));
lightningToggle.addEventListener('change', renderLightning);

document.getElementById('dpc-provider').addEventListener('change', () => selectProvider(false));
document.getElementById('rainviewer-provider').addEventListener('change', () => selectProvider(true));
