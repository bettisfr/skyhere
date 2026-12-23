'use strict';

const maximumMapZoom = 23;

function updateFrameTicks(slider, frameCount) {
    const ticks = slider.parentElement.querySelector('.frame-ticks');
    ticks.replaceChildren();
    for (let i = 0; i < frameCount; i++) ticks.append(document.createElement('span'));
}

function showMapUpdate(config, receivedAt = Date.now()) {
    const updated = document.getElementById('map-updated');
    const format = new Intl.DateTimeFormat(config.language, {
        hour: '2-digit', minute: '2-digit', timeZone: config.timeZone,
        hourCycle: config.clock24 ? 'h23' : 'h12',
    });
    updated.textContent = config.updated + ' · ' + format.format(receivedAt);
    updated.hidden = false;
}

// The base map style chosen in the settings: OpenStreetMap's colors, softened or gray (see map-theme.css).
function applyMapStyle(config) {
    document.documentElement.classList.toggle('dark-basemap', config.darkBasemap);
    if (config.mapStyle) document.documentElement.classList.add('map-' + config.mapStyle);
}

function createWeatherMap(element, center, zoom, options = {}) {
    const map = L.map(element, {minZoom: 0, maxZoom: maximumMapZoom, ...options}).setView(center, zoom);
    map.attributionControl.setPrefix(false);
    const basemap = map.createPane('basemap');
    basemap.style.zIndex = 190;
    L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
        pane: 'basemap', maxZoom: maximumMapZoom, maxNativeZoom: 19,
        attribution: '© <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>',
        referrerPolicy: 'strict-origin-when-cross-origin',
        ...(options.loadWhileMoving ? {updateWhenIdle: false} : {}),
    }).addTo(map);
    return map;
}

/**
 * Keeps a world map at least as tall as its view, so no empty band shows above the north pole or below
 * the south pole: the lowest zoom is the one where the world fills the height, and panning stops at the
 * edges of the projection. Needs a map made with a fractional zoomSnap.
 */
function fillWorldVertically(map, opening = null) {
    const edge = 85.0511;
    const bounds = L.latLngBounds([[-edge, -1e5], [edge, 1e5]]);
    // The view settles its size over several layouts: keep the opening view until the user moves the map.
    let touched = false;
    map.getContainer().addEventListener('pointerdown', () => { touched = true; }, {once: true});
    const fit = () => {
        const height = map.getSize().y;
        if (height <= 0) return;
        const zoom = Math.max(0, Math.ceil(Math.log2(height / 256) * 4) / 4);
        // Not setMinZoom: it starts an animated zoom that would finish after, and undo, the view set below.
        map.options.minZoom = zoom;
        map.fire('zoomlevelschange');
        if (opening && !touched) {
            map.setView(opening.center, zoom + opening.extraZoom, {animate: false});
        } else if (map.getZoom() < zoom) {
            map.setZoom(zoom, {animate: false});
        }
        map.panInsideBounds(bounds, {animate: false});
    };
    fit();
    // Only once the view fills the height: limited earlier, Leaflet would start an animated zoom of its own.
    map.setMaxBounds(bounds);
    map.options.maxBoundsViscosity = 1;
    map.on('resize', fit);
}

// The place's name from OpenStreetMap's Nominatim: the town or the nearest named area, then the country.
async function locatePlace(latitude, longitude, language) {
    try {
        const response = await fetch('https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=10'
            + `&lat=${latitude.toFixed(4)}&lon=${longitude.toFixed(4)}&accept-language=${language}`);
        if (!response.ok) return null;
        const result = await response.json();
        const address = result.address;
        if (!address) return null;
        const town = address.city || address.town || address.village || address.municipality || address.county
            || address.state_district || address.state || address.region;
        const parts = [town, address.country].filter(Boolean);
        return parts.length ? [...new Set(parts)].join(', ') : result.name || null;
    } catch (error) {
        return null;
    }
}

// Draw only the visible pieces of global imagery so deep zoom never stretches a DOM image to world size.
const GlobalRaster = L.GridLayer.extend({
    initialize(image, latitude, options) {
        L.setOptions(this, {maxZoom: maximumMapZoom, ...options});
        this.image = image;
        this.northLatitude = latitude;
    },

    // Paint the new image into the tiles already on the map, so an animation never shows them empty.
    setImage(image) {
        this.image = image;
        for (const key in this._tiles) {
            const {el, coords} = this._tiles[key];
            el.getContext('2d').clearRect(0, 0, el.width, el.height);
            this.drawTile(el, coords);
        }
        return this;
    },

    createTile(coords) {
        const size = this.getTileSize();
        const tile = document.createElement('canvas');
        tile.width = size.x;
        tile.height = size.y;
        return this.drawTile(tile, coords);
    },

    drawTile(tile, coords) {
        const size = this.getTileSize();
        const worldSize = this._map.options.crs.scale(coords.z);
        const north = this._map.project([this.northLatitude, 0], coords.z).y;
        const rasterHeight = worldSize - 2 * north;
        const inset = rasterHeight * (this.options.verticalInset || 0);
        const tileTop = coords.y * size.y;
        const top = Math.max(tileTop, north + inset);
        const bottom = Math.min(tileTop + size.y, worldSize - north - inset);
        if (bottom <= top) return tile;

        const width = this.image.naturalWidth || this.image.width;
        const height = this.image.naturalHeight || this.image.height;
        const context = tile.getContext('2d');
        context.drawImage(this.image,
            coords.x * size.x * width / worldSize, (top - north) * height / rasterHeight,
            size.x * width / worldSize, (bottom - top) * height / rasterHeight,
            0, top - tileTop, size.x, bottom - top);
        // Fade the imagery out towards its northern and southern edges instead of ending in a hard line.
        const fade = rasterHeight * (this.options.edgeFade || 0);
        if (fade > 0) {
            const north = this._map.project([this.northLatitude, 0], coords.z).y + inset;
            const south = worldSize - north;
            context.globalCompositeOperation = 'destination-out';
            for (const [edge, inward] of [[north, 1], [south, -1]]) {
                const near = edge - tileTop;
                const far = near + inward * fade;
                if (Math.max(near, far) < 0 || Math.min(near, far) > size.y) continue;
                const gradient = context.createLinearGradient(0, near, 0, far);
                gradient.addColorStop(0, 'rgba(0,0,0,1)');
                gradient.addColorStop(1, 'rgba(0,0,0,0)');
                context.fillStyle = gradient;
                context.fillRect(0, Math.min(near, far), size.x, Math.abs(far - near));
            }
            context.globalCompositeOperation = 'source-over';
        }
        return tile;
    },
});
