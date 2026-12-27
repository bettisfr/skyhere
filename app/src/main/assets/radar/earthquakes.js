'use strict';

let map;
let config;
let timeFormat;
let numberFormat;
let markers;
let faultLayer;
let faultLines = [];
let faultsLoading = false;
// By activity class (see data/faults); grey and purple as on the ITHACA site for faults to investigate and debated.
const faultColors = ['#d84b53', '#e8872d', '#d6a92a', '#6f86b4', '#8d9bb2', '#7d8794', '#8e44ad'];

function status(message) {
    const note = document.getElementById('status');
    note.textContent = message;
    note.hidden = !message;
}

function initialize(parameters) {
    config = parameters;
    document.documentElement.lang = config.language;
    document.documentElement.classList.toggle('dark', config.dark);
    applyMapStyle(config);
    document.getElementById('map').setAttribute('aria-label', config.mapLabel);
    document.getElementById('scope').textContent = config.scope;
    const source = document.getElementById('source');
    source.href = config.source;
    source.textContent = config.sourceName;
    document.getElementById("faults").hidden = !config.faults;
    const legend = document.getElementById('legend');
    legend.setAttribute('aria-label', config.magnitudeLabel);
    legend.textContent = config.magnitudeLabel;
    for (const {label, radius, color} of config.magnitudeBands) {
        const entry = document.createElement('span');
        entry.className = 'band';
        const dot = document.createElement('span');
        dot.className = 'dot';
        dot.style.setProperty('--size', (2 * radius) + 'px');
        dot.style.setProperty('--color', color);
        entry.append(dot, document.createTextNode(label));
        legend.append(entry);
    }
    timeFormat = new Intl.DateTimeFormat(config.language, {
        day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit',
        timeZone: config.timeZone, hourCycle: config.clock24 ? 'h23' : 'h12',
    });
    numberFormat = new Intl.NumberFormat(config.language, {minimumFractionDigits: 1, maximumFractionDigits: 1});
    if (config.selectedEvent) {
        const event = config.selectedEvent;
        document.body.classList.add('event-detail');
        source.href = event.url;
        source.textContent = config.openEvent + ' ↗';
        map = createWeatherMap('map', [event.lat, event.lon], 12, {preferCanvas: true});
        markers = L.layerGroup().addTo(map);
        showEarthquakes([event]);
        listenForTaps();
        setUpFaults();
        return;
    }
    const center = [config.lat, config.lon];
    map = createWeatherMap('map', center, 8, {preferCanvas: true});
    const coverage = L.circle(center, {
        radius: config.radiusKm * 1000, color: '#546eaa', dashArray: '6 5', weight: 2,
        fillOpacity: .05, interactive: false,
    }).addTo(map);
    const fittedZoom = map.getBoundsZoom(coverage.getBounds(), false, [40, 40]);
    map.setZoom(Math.min(15, fittedZoom + 1), {animate: false});
    L.circleMarker(center, {radius: 6, color: 'white', weight: 2, fillColor: '#435e94', fillOpacity: 1, interactive: false})
        .addTo(map);
    markers = L.layerGroup().addTo(map);
    listenForTaps();
    status(config.loading);
    setUpFaults();
}

// A tap opens the nearest earthquake, or else the nearest fault.
function listenForTaps() {
    map.on('click', ({containerPoint}) => {
        let closest;
        let distance = 22;
        markers.eachLayer(marker => {
            const offset = map.latLngToContainerPoint(marker.getLatLng()).distanceTo(containerPoint);
            if (offset <= distance) {
                closest = marker;
                distance = offset;
            }
        });
        if (closest) {
            closest.openPopup();
            return;
        }
        const fault = faultAt(containerPoint);
        if (fault) showFault(fault, map.containerPointToLatLng(containerPoint));
    });
}

// The faults of ISPRA ITHACA, loaded only when the reader turns the layer on.
function setUpFaults() {
    if (!config.faults) return;
    const toggle = document.getElementById('fault-toggle');
    document.getElementById('fault-title').textContent = config.faults.title;
    // On unless the reader turned the layer off.
    let on = true;
    try { on = localStorage.getItem('capable-faults') !== '0'; } catch (error) { }
    toggle.checked = on;
    toggle.addEventListener('change', () => {
        try { localStorage.setItem('capable-faults', toggle.checked ? '1' : '0'); } catch (error) { }
        showFaults(toggle.checked);
    });
    if (on) showFaults(true);
}

function showFaults(visible) {
    const row = document.getElementById('faults');
    row.querySelectorAll('.fault-band').forEach(element => element.remove());
    if (!visible) {
        if (faultLayer) faultLayer.remove();
        map.attributionControl.removeAttribution(config.faults.attribution);
        return;
    }
    config.faults.activity.forEach((label, index) => {
        if (index === 4) return;
        const entry = document.createElement('span');
        entry.className = 'fault-band';
        const line = document.createElement('span');
        line.className = 'fault-line';
        line.style.setProperty('--color', faultColors[index]);
        entry.append(line, document.createTextNode(label));
        row.append(entry);
    });
    map.attributionControl.addAttribution(config.faults.attribution);
    if (faultLayer) {
        faultLayer.addTo(map);
        return;
    }
    if (faultsLoading) return;
    faultsLoading = true;
    // The app answers from its cache, or downloads the table the first time.
    fetch('ithaca-faults.json').then(response => {
        if (!response.ok) throw new Error(response.status);
        return response.json();
    }).then(faults => {
        const pane = map.createPane('faults');
        pane.style.zIndex = 380;
        const renderer = L.canvas({pane: 'faults', padding: .3});
        faultLayer = L.layerGroup();
        for (const [name, system, kinematics, activity, lines] of faults) {
            const latLngs = lines.map(line => {
                const points = [];
                for (let index = 0; index < line.length; index += 2) points.push([line[index], line[index + 1]]);
                return points;
            });
            const polyline = L.polyline(latLngs, {renderer, color: faultColors[activity],
                weight: activity <= 1 ? 2.5 : activity === 5 ? 1.3 : 1.8, opacity: activity === 5 ? .8 : .95, interactive: false});
            polyline.fault = {name, system, kinematics, activity};
            faultLines.push(polyline);
            polyline.addTo(faultLayer);
        }
        if (document.getElementById('fault-toggle').checked) faultLayer.addTo(map);
    }).catch(() => {
        // Turning the layer off and on tries again.
        if (!document.getElementById('fault-toggle').checked) return;
        row.querySelectorAll('.fault-band').forEach(element => element.remove());
        const note = document.createElement('span');
        note.className = 'fault-band';
        note.textContent = config.faults.unavailable;
        row.append(note);
    }).finally(() => { faultsLoading = false; });
}

// The fault drawn nearest to a tap, within a few pixels, or null.
function faultAt(point) {
    if (!faultLayer || !map.hasLayer(faultLayer)) return null;
    let closest = null;
    let best = 12;
    const view = map.getBounds().pad(.1);
    for (const polyline of faultLines) {
        if (!view.intersects(polyline.getBounds())) continue;
        for (const line of polyline.getLatLngs()) {
            let previous = map.latLngToContainerPoint(line[0]);
            for (let index = 1; index < line.length; index++) {
                const next = map.latLngToContainerPoint(line[index]);
                const distance = L.LineUtil.pointToSegmentDistance(point, previous, next);
                if (distance < best) {
                    best = distance;
                    closest = polyline;
                }
                previous = next;
            }
        }
    }
    return closest;
}

function showFault(polyline, latLng) {
    const {name, system, kinematics, activity} = polyline.fault;
    const popup = document.createElement('div');
    const title = document.createElement('strong');
    title.textContent = name;
    popup.append(title);
    if (system && system !== name) {
        const group = document.createElement('div');
        group.textContent = system;
        popup.append(group);
    }
    const kind = config.faults.kinematics[kinematics];
    if (kind) {
        const movement = document.createElement('div');
        movement.textContent = kind;
        popup.append(movement);
    }
    const age = document.createElement('div');
    // Faults to investigate and debated faults are a category, not an age.
    age.textContent = (activity >= 5 ? '' : config.faults.lastActivity + ' ') + config.faults.activity[activity];
    popup.append(age);
    L.popup().setLatLng(latLng).setContent(popup).openOn(map);
}

function showEarthquakes(events) {
    markers.clearLayers();
    for (const event of [...events].sort((first, second) => first.magnitude - second.magnitude)) {
        const popup = document.createElement('div');
        const title = document.createElement('strong');
        title.textContent = event.magnitudeType + ' ' + numberFormat.format(event.magnitude) + ' · ' + event.zone;
        const when = document.createElement('div');
        when.textContent = timeFormat.format(event.time);
        const depth = document.createElement('div');
        depth.textContent = config.depthLabel + ' ' + numberFormat.format(event.depth) + ' km';
        popup.append(title, when, depth);
        if (!config.selectedEvent) {
            const link = document.createElement('a');
            link.href = event.url;
            link.textContent = 'INGV ↗';
            popup.append(link);
        }
        const band = config.magnitudeBands.find(item => item.limit === undefined || event.magnitude < item.limit);
        const marker = L.circleMarker([event.lat, event.lon], {
            radius: config.selectedEvent ? Math.max(8, band.radius) : band.radius,
            color: '#303942', weight: 1, fillColor: band.color, fillOpacity: .9, interactive: Boolean(config.selectedEvent),
        }).bindPopup(popup, {autoPan: !config.selectedEvent}).addTo(markers);
        if (config.selectedEvent) marker.openPopup();
    }
    status(events.length ? '' : config.empty);
}
