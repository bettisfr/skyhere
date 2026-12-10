'use strict';

// Distance between two points: A starts on the chosen place, a tap puts B, and both can be dragged.
let map;
let strings;
let ends = [];
let route;
let label;
let names = ['', ''];
let lookups = [0, 0];

function radians(degrees) { return degrees * Math.PI / 180; }
function degrees(radians) { return radians * 180 / Math.PI; }

// Vincenty's inverse formula on the WGS 84 ellipsoid: metres and the initial bearing. Nearly antipodal
// points, where it does not converge, fall back to the sphere.
function geodesic(from, to) {
    const a = 6378137;
    const f = 1 / 298.257223563;
    const b = a * (1 - f);
    const L = radians(to.lng - from.lng);
    const U1 = Math.atan((1 - f) * Math.tan(radians(from.lat)));
    const U2 = Math.atan((1 - f) * Math.tan(radians(to.lat)));
    const sinU1 = Math.sin(U1), cosU1 = Math.cos(U1), sinU2 = Math.sin(U2), cosU2 = Math.cos(U2);
    let lambda = L;
    let sinSigma, cosSigma, sigma, cosSqAlpha, cos2SigmaM, sinLambda, cosLambda;
    for (let iteration = 0; iteration < 200; iteration++) {
        sinLambda = Math.sin(lambda);
        cosLambda = Math.cos(lambda);
        sinSigma = Math.hypot(cosU2 * sinLambda, cosU1 * sinU2 - sinU1 * cosU2 * cosLambda);
        if (sinSigma === 0) return {meters: 0, bearing: 0};
        cosSigma = sinU1 * sinU2 + cosU1 * cosU2 * cosLambda;
        sigma = Math.atan2(sinSigma, cosSigma);
        const sinAlpha = cosU1 * cosU2 * sinLambda / sinSigma;
        cosSqAlpha = 1 - sinAlpha * sinAlpha;
        cos2SigmaM = cosSqAlpha === 0 ? 0 : cosSigma - 2 * sinU1 * sinU2 / cosSqAlpha;
        const C = f / 16 * cosSqAlpha * (4 + f * (4 - 3 * cosSqAlpha));
        const previous = lambda;
        lambda = L + (1 - C) * f * sinAlpha * (sigma + C * sinSigma * (cos2SigmaM + C * cosSigma * (-1 + 2 * cos2SigmaM ** 2)));
        if (Math.abs(lambda - previous) < 1e-12) {
            const uSq = cosSqAlpha * (a * a - b * b) / (b * b);
            const A = 1 + uSq / 16384 * (4096 + uSq * (-768 + uSq * (320 - 175 * uSq)));
            const B = uSq / 1024 * (256 + uSq * (-128 + uSq * (74 - 47 * uSq)));
            const deltaSigma = B * sinSigma * (cos2SigmaM + B / 4 * (cosSigma * (-1 + 2 * cos2SigmaM ** 2)
                - B / 6 * cos2SigmaM * (-3 + 4 * sinSigma ** 2) * (-3 + 4 * cos2SigmaM ** 2)));
            const bearing = degrees(Math.atan2(cosU2 * sinLambda, cosU1 * sinU2 - sinU1 * cosU2 * cosLambda));
            return {meters: b * A * (sigma - deltaSigma), bearing: (bearing + 360) % 360};
        }
    }
    const phi1 = radians(from.lat), phi2 = radians(to.lat), dLambda = radians(to.lng - from.lng);
    const central = 2 * Math.asin(Math.sqrt(Math.sin((phi2 - phi1) / 2) ** 2
        + Math.cos(phi1) * Math.cos(phi2) * Math.sin(dLambda / 2) ** 2));
    const bearing = degrees(Math.atan2(Math.sin(dLambda) * Math.cos(phi2),
        Math.cos(phi1) * Math.sin(phi2) - Math.sin(phi1) * Math.cos(phi2) * Math.cos(dLambda)));
    return {meters: 6371008.8 * central, bearing: (bearing + 360) % 360};
}

// Points along the great circle, with longitudes kept continuous so the line crosses the date line cleanly.
function greatCircle(from, to) {
    const toVector = point => {
        const phi = radians(point.lat), lambda = radians(point.lng);
        return [Math.cos(phi) * Math.cos(lambda), Math.cos(phi) * Math.sin(lambda), Math.sin(phi)];
    };
    const p = toVector(from), q = toVector(to);
    const angle = Math.acos(Math.max(-1, Math.min(1, p[0] * q[0] + p[1] * q[1] + p[2] * q[2])));
    const steps = Math.max(2, Math.ceil(degrees(angle) / 1.5));
    const points = [];
    let previousLng = from.lng;
    for (let i = 0; i <= steps; i++) {
        const t = i / steps;
        let v;
        if (angle < 1e-9) v = p;
        else {
            const s = Math.sin(angle);
            const k1 = Math.sin((1 - t) * angle) / s, k2 = Math.sin(t * angle) / s;
            v = [k1 * p[0] + k2 * q[0], k1 * p[1] + k2 * q[1], k1 * p[2] + k2 * q[2]];
        }
        const lat = degrees(Math.atan2(v[2], Math.hypot(v[0], v[1])));
        let lng = degrees(Math.atan2(v[1], v[0]));
        while (lng - previousLng > 180) lng -= 360;
        while (lng - previousLng < -180) lng += 360;
        previousLng = lng;
        points.push([lat, lng]);
    }
    return points;
}

function number(value, digits = 0) {
    return value.toLocaleString(strings.language, {maximumFractionDigits: digits, minimumFractionDigits: digits});
}

function lengthText(meters) {
    return meters < 10000 ? `${number(meters / 1000, 2)} km` : `${number(meters / 1000)} km`;
}

function direction(bearing) {
    return strings.directions[Math.round(bearing / 22.5) % 16];
}

function wrapped(latlng) {
    return L.latLng(latlng.lat, ((latlng.lng + 180) % 360 + 360) % 360 - 180);
}

function endIcon(letter) {
    return L.divIcon({className: '', html: `<div class="end ${letter.toLowerCase()}">${letter}</div>`, iconSize: [24, 24], iconAnchor: [12, 12]});
}

function lookUp(index) {
    const point = wrapped(ends[index].getLatLng());
    const lookup = ++lookups[index];
    names[index] = '';
    show();
    locatePlace(point.lat, point.lng, strings.language).then(name => {
        if (lookup !== lookups[index]) return;
        names[index] = name || strings.openSea;
        show();
    });
}

function show() {
    const distance = document.getElementById('distance');
    const details = document.getElementById('details');
    const named = document.getElementById('ends');
    if (ends.length < 2) {
        distance.textContent = strings.tapHint;
        details.textContent = '';
        named.textContent = names[0] ? `A · ${names[0]}` : '';
        return;
    }
    const from = wrapped(ends[0].getLatLng());
    const to = wrapped(ends[1].getLatLng());
    const {meters, bearing} = geodesic(from, to);
    distance.textContent = lengthText(meters);
    details.textContent = `${number(meters / 1609.344, meters < 16093 ? 2 : 0)} mi · ${number(meters / 1852, meters < 18520 ? 2 : 0)} NM · `
        + strings.bearing.replace('%1$s', `${Math.round(bearing) % 360}° ${direction(bearing)}`);
    named.textContent = [`A · ${names[0] || '…'}`, `B · ${names[1] || '…'}`].join('\n');
    named.style.whiteSpace = 'pre-line';
    const line = greatCircle(ends[0].getLatLng(), ends[1].getLatLng());
    route.setLatLngs(line);
    label.setLatLng(line[Math.floor(line.length / 2)]).setContent(lengthText(meters));
    if (!map.hasLayer(label)) label.addTo(map);
}

function addEnd(latlng, index) {
    const marker = L.marker(latlng, {draggable: true, icon: endIcon(index === 0 ? 'A' : 'B'), autoPan: true}).addTo(map);
    marker.on('drag', show);
    marker.on('dragend', () => lookUp(index));
    ends[index] = marker;
    lookUp(index);
}

function initialize(config) {
    strings = config;
    document.documentElement.lang = config.language;
    document.documentElement.classList.toggle('dark', config.dark);
    document.getElementById('map').setAttribute('aria-label', config.mapLabel);
    map = createWeatherMap('map', [config.lat, config.lon], 4, {worldCopyJump: false, minZoom: 1});
    route = L.polyline([], {color: '#d84b53', weight: 3, opacity: .9, dashArray: '8 6', interactive: false}).addTo(map);
    label = L.tooltip({permanent: true, direction: 'center', className: 'length', interactive: false});
    addEnd(L.latLng(config.lat, config.lon), 0);
    names[0] = config.place;
    lookups[0]++;
    map.on('click', ({latlng}) => {
        if (ends[1]) {
            ends[1].setLatLng(latlng);
            lookUp(1);
        } else {
            addEnd(latlng, 1);
        }
        show();
    });
    show();
}
