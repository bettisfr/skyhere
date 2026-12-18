'use strict';

let map, center, markers, nationalBounds, config;
let initialView = true;

function initialize(options) {
    config = options;
    document.documentElement.lang = config.language;
    document.documentElement.classList.toggle('dark', config.dark);
    applyMapStyle(config);
    document.getElementById('catalog').textContent = config.webcams.length ? config.webcamCatalog : config.webcamLoading;
    center = L.latLng(Math.max(-85, Math.min(85, config.lat)), config.lon);
    map = createWeatherMap('map', center, 12);
    const italy = document.getElementById('italy');
    italy.textContent = config.webcamItaly;
    markers = L.layerGroup().addTo(map);
    italy.addEventListener('click', () => {
        if (nationalBounds.isValid()) map.fitBounds(nationalBounds, {padding: [24, 24]});
    });
    L.circleMarker(center, {radius: 6, color: '#fff', weight: 2, fillColor: '#3086ea',
        fillOpacity: 1, interactive: false}).addTo(map);
    showWebcams(config.webcams);
}

function showWebcams(catalog) {
    markers.clearLayers();
    nationalBounds = L.latLngBounds([]);
    const distance = new Intl.NumberFormat(config.language, {maximumFractionDigits: 1});
    let farthest = 0;
    for (const camera of catalog) {
        const point = L.latLng(camera.lat, camera.lon);
        nationalBounds.extend(point);
        const km = center.distanceTo(point) / 1000;
        if (km <= 25) farthest = Math.max(farthest, km);
        const popup = document.createElement('div');
        popup.className = 'camera-popup';
        const title = document.createElement('strong');
        title.textContent = camera.name;
        const info = document.createElement('div');
        info.textContent = camera.source + ' · ' + distance.format(km) + ' km';
        popup.append(title, info);
        const video = [camera.liveUrl, camera.url].find(url =>
            typeof url === 'string' && /^https:\/\/(?:www\.)?(?:youtube\.com\/(?:watch\?|live\/)|youtu\.be\/)/i.test(url));
        if (video) {
            const live = document.createElement('a');
            live.href = video;
            live.textContent = config.webcamLive;
            popup.append(live);
        }
        const icon = L.divIcon({className: 'camera-pin',
            html: `<svg width="26" height="32" viewBox="0 0 26 32" aria-hidden="true">
                <path d="M13 1.5a11 11 0 0 0-11 11c0 6 6.8 11.6 11 17.5 4.2-5.9 11-11.5 11-17.5a11 11 0 0 0-11-11Z"
                    fill="#fff" stroke="currentColor" stroke-width="1.5"/>
                <rect x="6.5" y="9" width="9" height="7" rx="1.4" fill="currentColor"/>
                <path d="m15 11 4-2v7l-4-2Z" fill="currentColor"/>
            </svg>`,
            iconSize: [26, 32], iconAnchor: [13, 30], popupAnchor: [0, -28]});
        L.marker(point, {icon, title: camera.name, alt: camera.name}).bindPopup(popup).addTo(markers);
    }
    document.getElementById('italy').disabled = !nationalBounds.isValid();
    if (initialView && farthest > 0) map.setView(center, Math.min(13, map.getBoundsZoom(center.toBounds(farthest * 2600))));
    // Before the first download the list is empty: frame the cameras once they arrive.
    if (catalog.length) {
        initialView = false;
        document.getElementById('catalog').textContent = config.webcamCatalog;
    }
}

/** The download failed: the saved list, if any, stays on the map; with none, say so. */
function catalogUnavailable() {
    if (!markers.getLayers().length) document.getElementById('catalog').textContent = config.webcamUnavailable;
}
