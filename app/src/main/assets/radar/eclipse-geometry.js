'use strict';

const radians = Math.PI / 180;
const maxLatitude = 85;
const observerEccentricitySquared = .00669437999014;
const centralBand = 7;
const coverageStep = .5;
const centralStep = .25;
const solarThresholds = [.00001, .2, .4, .6, .8, .9];
const horizonOffset = 3;

function observer(latitude) {
    const phi = latitude * radians;
    const sin = Math.sin(phi);
    const normal = 1 / Math.sqrt(1 - observerEccentricitySquared * sin * sin);
    return [Math.cos(phi) * normal, (1 - observerEccentricitySquared) * sin * normal];
}

function polynomial(coefficients, hour) {
    return coefficients.reduceRight((value, coefficient) => value * hour + coefficient, 0);
}

// Seconds between uniform time and UTC, instead of NASA's prediction in the elements.
// Must be the same as SolarEclipses.DELTA_T.
const deltaT = 69;

function solarSamples(elements, stepMinutes) {
    const [, , , , start, end, x, y, d, mu, l1, l2] = elements;
    const count = Math.ceil((end - start) * 60 / stepMinutes);
    return Array.from({length: count + 1}, (_, index) => {
        const time = start + (end - start) * index / count;
        const declination = polynomial(d, time) * radians;
        const hourAngle = (polynomial(mu, time) - deltaT * 360 / 86164) * radians;
        return {
            x: polynomial(x, time), y: polynomial(y, time),
            sinD: Math.sin(declination), cosD: Math.cos(declination),
            sinH: Math.sin(hourAngle), cosH: Math.cos(hourAngle), hourAngle,
            partialRadius: polynomial(l1, time), centralRadius: polynomial(l2, time),
        };
    });
}

// The Sun's height for an observer: the sine of its altitude, roughly; negative below the horizon.
function sunHeight(sample, horizontal, vertical, sinLongitude, cosLongitude) {
    const cosH = sample.cosH * cosLongitude - sample.sinH * sinLongitude;
    return vertical * sample.sinD + horizontal * cosH * sample.cosD;
}
// The fraction of the Sun covered. Below the horizon it is 0, unless belowHorizon asks for the geometric
// coverage there too, which continues smoothly through sunset.
function solarObscuration(sample, horizontal, vertical, sinLongitude, cosLongitude, partialSlope, centralSlope,
                          belowHorizon = false) {
    const sinH = sample.sinH * cosLongitude + sample.cosH * sinLongitude;
    const cosH = sample.cosH * cosLongitude - sample.sinH * sinLongitude;
    const meridian = horizontal * cosH;
    let zeta = vertical * sample.sinD + meridian * sample.cosD;
    if (zeta <= 0) {
        if (!belowHorizon) return 0;
        zeta = 0;
    }
    const dx = sample.x - horizontal * sinH;
    const dy = sample.y - (vertical * sample.cosD - meridian * sample.sinD);
    const separationSquared = dx * dx + dy * dy;
    // The reduced penumbral radius is the sum of the apparent radii; the
    // signed central radius is their difference (Sun minus Moon).
    const sum = sample.partialRadius - zeta * partialSlope;
    if (separationSquared >= sum * sum) return 0;
    const difference = sample.centralRadius - zeta * centralSlope;
    const sun = (sum + difference) / 2;
    const moon = (sum - difference) / 2;
    if (sun <= 0 || moon <= 0) return 0;
    if (separationSquared <= difference * difference) return Math.min(1, (moon / sun) ** 2);

    const distance = Math.sqrt(separationSquared);
    const sunSquared = sun * sun;
    const moonSquared = moon * moon;
    const acos = value => Math.acos(Math.max(-1, Math.min(1, value)));
    const sunAngle = 2 * acos((separationSquared + sunSquared - moonSquared) / (2 * distance * sun));
    const moonAngle = 2 * acos((separationSquared + moonSquared - sunSquared) / (2 * distance * moon));
    const overlap = (sunSquared * (sunAngle - Math.sin(sunAngle))
        + moonSquared * (moonAngle - Math.sin(moonAngle))) / 2;
    return Math.max(0, Math.min(1, overlap / (Math.PI * sunSquared)));
}


// Encode contiguous cells as [south, north, west, east, band]. Longitude is split at ±180°.
function coverageBands(step, classify) {
    const longitudes = Array.from({length: Math.round(360 / step)}, (_, i) => {
        const angle = (-180 + (i + .5) * step) * radians;
        return [Math.sin(angle), Math.cos(angle)];
    });
    const bands = [];
    for (let row = 0; row < 2 * maxLatitude / step; row++) {
        const south = -maxLatitude + row * step;
        const north = Math.min(maxLatitude, south + step);
        const latitude = (south + north) / 2;
        const [horizontal, vertical] = observer(latitude);
        let runBand = 0;
        let runStart = 0;
        for (let column = 0; column <= longitudes.length; column++) {
            const band = column === longitudes.length ? 0
                : classify(row, column, horizontal, vertical, ...longitudes[column], latitude);
            if (band === runBand) continue;
            if (runBand) bands.push([south, north, runStart * step - 180, column * step - 180, runBand]);
            runStart = column;
            runBand = band;
        }
    }
    return bands;
}

// How far inside the umbra or antumbra a point is, in fundamental-plane units: negative outside it,
// NaN where the Sun is below the horizon.
function shadowMargin(sample, horizontal, vertical, sinLongitude, cosLongitude, radius, slope) {
    const sinH = sample.sinH * cosLongitude + sample.cosH * sinLongitude;
    const cosH = sample.cosH * cosLongitude - sample.sinH * sinLongitude;
    const meridian = horizontal * cosH;
    const zeta = vertical * sample.sinD + meridian * sample.cosD;
    if (zeta <= 0) return NaN;
    const x = sample.x - horizontal * sinH;
    const y = sample.y - (vertical * sample.cosD - meridian * sample.sinD);
    return Math.abs(radius - zeta * slope) - Math.hypot(x, y);
}
function centerOfShadow(sample) {
    const distanceSquared = sample.x * sample.x + sample.y * sample.y;
    if (distanceSquared >= 1) return null;
    const zeta = Math.sqrt(1 - distanceSquared);
    const sinLatitude = sample.y * sample.cosD + zeta * sample.sinD;
    const latitude = Math.asin(Math.max(-1, Math.min(1, sinLatitude))) / radians;
    const meridian = zeta * sample.cosD - sample.y * sample.sinD;
    const longitude = (Math.atan2(sample.x, meridian) - sample.hourAngle) / radians;
    return [latitude, ((longitude + 540) % 360) - 180];
}

// The central path as cells, plus a field of how far each cell gets inside the umbra or antumbra
// (its radius minus the distance from its axis, at best), offset like the horizon fields.
function centralBands(samples, slope) {
    const step = centralStep;
    const cellColumns = 360 / step;
    const field = new Float32Array(cellColumns * (2 * maxLatitude / step));
    const cells = new Map();
    for (const sample of samples) {
        const center = centerOfShadow(sample);
        if (!center) continue;
        const [latitude, longitude] = center;
        const spread = 4 / Math.max(.12, Math.cos(latitude * radians));
        for (let row = Math.max(0, Math.floor((latitude + maxLatitude - 4) / step));
                row < Math.min(2 * maxLatitude / step, (latitude + maxLatitude + 4) / step); row++) {
            const [horizontal, vertical] = observer(-maxLatitude + (row + .5) * step);
            for (let column = Math.floor((longitude + 180 - spread) / step);
                    column < (longitude + 180 + spread) / step; column++) {
                const wrappedColumn = (column + cellColumns) % cellColumns;
                const angle = (-180 + (wrappedColumn + .5) * step) * radians;
                const margin = shadowMargin(sample, horizontal, vertical, Math.sin(angle), Math.cos(angle),
                    sample.centralRadius, slope);
                const index = row * cellColumns + wrappedColumn;
                if (Number.isFinite(margin) && margin + horizonOffset > field[index]) field[index] = margin + horizonOffset;
                if (margin < 0 || cells.get(row)?.has(wrappedColumn)) continue;
                if (!cells.has(row)) cells.set(row, new Set());
                cells.get(row).add(wrappedColumn);
            }
        }
    }
    return {bands: coverageBands(step, (row, column) => cells.get(row)?.has(column) ? centralBand : 0), field};
}

function solarGeometry(date, useExactPath) {
    if (typeof solarElements === 'undefined') importScripts('eclipse-elements.js');
    const elements = solarElements[date];
    if (!elements) return null;
    const [type, latitude, predictedLongitude, predictedDeltaT, , , , , , , , , partialSlope, centralSlope] = elements;
    const longitude = predictedLongitude + (deltaT - predictedDeltaT) * 360 / 86164;
    const samples = solarSamples(elements, 3);
    const width = 360 / coverageStep;
    const size = width * (2 * maxLatitude / coverageStep);
    // One field per coverage threshold: at best during the eclipse, the lesser of the coverage above the
    // threshold and the Sun's height. Both vary smoothly, so the bands end smoothly where the Sun sets.
    const fields = solarThresholds.map(() => new Float32Array(size));
    const levels = new Float64Array(solarThresholds.length);
    const bands = coverageBands(coverageStep, (row, column, horizontal, vertical, sinLon, cosLon) => {
        levels.fill(-2);
        // Moments without coverage only add min(-threshold, height): keep their highest Sun for the end.
        let uncoveredHeight = -2;
        let previousCoverage = 0;
        let previousHeight = -2;
        for (let index = 0; index < samples.length; index++) {
            const sample = samples[index];
            const coverage = solarObscuration(sample, horizontal, vertical, sinLon, cosLon, partialSlope, centralSlope, true);
            const height = sunHeight(sample, horizontal, vertical, sinLon, cosLon);
            if (coverage <= 0 && previousCoverage <= 0) {
                if (height > uncoveredHeight) uncoveredHeight = height;
            } else {
                // Coverage and height change almost linearly between samples, so the best moment can fall
                // between them: where the rising one meets the falling one. Without this the end of the
                // eclipse at sunset is a row of teeth, one per sample.
                const coverageRate = coverage - previousCoverage;
                const heightRate = height - previousHeight;
                for (let level = 0; level < levels.length; level++) {
                    const threshold = solarThresholds[level];
                    let value = Math.min(coverage - threshold, height);
                    if (index > 0 && coverageRate !== heightRate) {
                        const fraction = (previousHeight - previousCoverage + threshold) / (coverageRate - heightRate);
                        if (fraction > 0 && fraction < 1) value = Math.max(value, previousHeight + heightRate * fraction);
                    }
                    if (value > levels[level]) levels[level] = value;
                }
            }
            previousCoverage = coverage;
            previousHeight = height;
        }
        for (let level = 0; level < levels.length; level++) {
            const value = Math.max(levels[level], Math.min(-solarThresholds[level], uncoveredHeight));
            fields[level][row * width + column] = value + horizonOffset;
        }
        return 0;
    });
    let centralField = null;
    if (!useExactPath && /[ATH]/.test(type)) {
        const central = centralBands(solarSamples(elements, .75), centralSlope);
        bands.push(...central.bands);
        centralField = central.field;
    }
    return {type, bands, fields, centralField, center: [latitude, longitude]};
}

// For lunar eclipses and transits: how far the body clears its horizon at best and at worst during the
// event, offset by 3 so the contour at 3 separates the cells from the empty margin around the grid.
function horizonGeometry(contacts) {
    if (contacts.length < 2) return null;
    const samples = contacts.map(([latitude, longitude, horizon]) => {
        const declination = latitude * radians;
        const longitudeRadians = longitude * radians;
        return [Math.sin(declination), Math.cos(declination), Math.sin(longitudeRadians),
            Math.cos(longitudeRadians), Math.sin(horizon * radians)];
    });
    const width = 360 / coverageStep;
    const size = width * (2 * maxLatitude / coverageStep);
    const best = new Float32Array(size);
    const worst = new Float32Array(size);
    coverageBands(coverageStep, (row, column, _horizontal, _vertical, sinLon, cosLon, latitude) => {
        const phi = latitude * radians;
        const sinLat = Math.sin(phi);
        const cosLat = Math.cos(phi);
        let highest = -2;
        let lowest = 2;
        for (const [sinD, cosD, sinMoonLon, cosMoonLon, horizon] of samples) {
            const clearance = sinLat * sinD + cosLat * cosD * (cosLon * cosMoonLon + sinLon * sinMoonLon) - horizon;
            highest = Math.max(highest, clearance);
            lowest = Math.min(lowest, clearance);
        }
        best[row * width + column] = highest + horizonOffset;
        worst[row * width + column] = lowest + horizonOffset;
        return 0;
    });
    return {best, worst};
}


function smoothRing(ring) {
    // Round each join while keeping the contour within the local sampled cells.
    for (let pass = 0; pass < 2; pass++) {
        const rounded = [];
        for (let i = 0; i < ring.length; i++) {
            const [y, x] = ring[i];
            const [nextY, nextX] = ring[(i + 1) % ring.length];
            rounded.push([y * .75 + nextY * .25, x * .75 + nextX * .25],
                [y * .25 + nextY * .75, x * .25 + nextX * .75]);
        }
        ring = rounded;
    }
    return ring;
}

// Marching squares over a field sampled at cell centres, joined into smoothed rings.
function fieldContour(field, threshold, step = coverageStep) {
    const width = 360 / step;
    const height = 2 * maxLatitude / step;
    const stride = width + 2;
    const links = new Map();
    const vertices = new Map();
    function sample(x, y) {
        return x > 0 && x <= width && y > 0 && y <= height ? field[(y - 1) * width + x - 1] : 0;
    }
    function connect(first, second) {
        if (!links.has(first)) links.set(first, []);
        if (!links.has(second)) links.set(second, []);
        links.get(first).push(second);
        links.get(second).push(first);
    }
    for (let y = 0; y <= height; y++) {
        for (let x = 0; x <= width; x++) {
            const values = [sample(x, y), sample(x + 1, y), sample(x + 1, y + 1), sample(x, y + 1)];
            const inside = values.map(value => value >= threshold);
            if (inside.every(Boolean) || !inside.some(Boolean)) continue;
            const corner = y * stride + x;
            const edges = [2 * corner, 2 * (corner + 1) + 1, 2 * (corner + stride), 2 * corner + 1];
            const crossings = [];
            for (let side = 0; side < 4; side++) {
                if (inside[side] === inside[(side + 1) % 4]) continue;
                const edge = edges[side];
                crossings.push(edge);
                if (vertices.has(edge)) continue;
                const point = Math.floor(edge / 2);
                const startX = point % stride;
                const startY = Math.floor(point / stride);
                const vertical = edge % 2 === 1;
                const before = sample(startX, startY);
                const after = sample(startX + (vertical ? 0 : 1), startY + (vertical ? 1 : 0));
                const fraction = (threshold - before) / (after - before);
                vertices.set(edge, [startY + (vertical ? fraction : 0), startX + (vertical ? 0 : fraction)]);
            }
            if (crossings.length === 2) {
                connect(crossings[0], crossings[1]);
            } else {
                const centerInside = values.reduce((sum, value) => sum + value, 0) >= 4 * threshold;
                const paired = centerInside === inside[0];
                connect(edges[0], edges[paired ? 1 : 3]);
                connect(edges[2], edges[paired ? 3 : 1]);
            }
        }
    }
    const rings = [];
    while (links.size) {
        const start = links.keys().next().value;
        const ring = [];
        let previous = -1;
        let current = start;
        do {
            ring.push(vertices.get(current));
            const neighbors = links.get(current);
            const next = neighbors[0] === previous ? neighbors[1] : neighbors[0];
            links.delete(current);
            previous = current;
            current = next;
        } while (current !== start);
        rings.push(smoothRing(ring).map(([y, x]) => [
            Math.max(-maxLatitude, Math.min(maxLatitude, (y - .5) * step - maxLatitude)),
            Math.max(-180, Math.min(180, (x - .5) * step - 180)),
        ]));
    }
    return rings;
}

function vectorGeometry(geometry, solar) {
    if (!geometry) return null;
    const {bands, type} = geometry;
    const layers = [];
    const count = solar ? centralBand : 2;
    for (let band = 1; band <= count; band++) {
        const central = solar && band === centralBand;
        // The exact 2027 path is drawn by the page; other eclipses may have no central path.
        if (central && !geometry.centralField) continue;
        // Visible at some time during the event (1) or for all of it (2), from smooth contours.
        const rings = !solar ? fieldContour(band === 1 ? geometry.best : geometry.worst, horizonOffset)
            : !central ? fieldContour(geometry.fields[band - 1], horizonOffset)
            : fieldContour(geometry.centralField, horizonOffset, centralStep);
        if (rings.length) layers.push({band, rings});
    }
    const central = solar ? (bands || []).filter(row => row[4] === centralBand)
        .map(([south, north, west, east]) => [(south + north) / 2, (west + east) / 2]) : [];
    return {type, layers, central};
}

self.onmessage = ({data}) => {
    const {date, kind, contacts, useExactPath} = data;
    const solar = kind === 'solar';
    self.postMessage(vectorGeometry(solar ? solarGeometry(date, useExactPath) : horizonGeometry(contacts), solar));
};
