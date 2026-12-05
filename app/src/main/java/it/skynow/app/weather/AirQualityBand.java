package it.skynow.app.weather;

import it.skynow.app.R;

public enum AirQualityBand {
    GOOD(20, R.color.signal_green, R.string.aqi_good),
    FAIR(40, R.color.signal_lime, R.string.aqi_fair),
    MODERATE(60, R.color.signal_yellow, R.string.aqi_moderate),
    POOR(80, R.color.signal_red, R.string.aqi_poor),
    VERY_POOR(100, R.color.signal_deep_red, R.string.aqi_very_poor),
    EXTREME(Integer.MAX_VALUE, R.color.signal_purple, R.string.aqi_extreme);

    private static final AirQualityBand[] BANDS = values();
    public final int upper;
    public final int colorRes;
    public final int label;

    AirQualityBand(int upper, int color, int label) {
        this.upper = upper;
        this.colorRes = color;
        this.label = label;
    }

    public static AirQualityBand forIndex(long index) {
        for (AirQualityBand band : BANDS) {
            if (index <= band.upper) return band;
        }
        return EXTREME;
    }

    // Open-Meteo's European AQI bands for hourly concentrations in µg/m³.
    public static AirQualityBand forConcentration(String pollutant, double value) {
        if (!Double.isFinite(value) || value < 0) return null;
        int[] thresholds;
        switch (pollutant) {
            case "pm2_5": thresholds = new int[]{5, 15, 50, 90, 140}; break;
            case "pm10": thresholds = new int[]{15, 45, 120, 195, 270}; break;
            case "ozone": thresholds = new int[]{60, 100, 120, 160, 180}; break;
            case "nitrogen_dioxide": thresholds = new int[]{10, 25, 60, 100, 150}; break;
            case "sulphur_dioxide": thresholds = new int[]{20, 40, 125, 190, 275}; break;
            default: return null;
        }
        for (int i = 0; i < thresholds.length; i++) {
            if (value <= thresholds[i]) return BANDS[i];
        }
        return EXTREME;
    }
}
