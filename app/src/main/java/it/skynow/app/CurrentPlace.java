package it.skynow.app;

import android.os.Bundle;
import org.json.JSONObject;

/**
 * The place whose forecast is shown, chosen by the user or found by the phone, and separately where the phone
 * was last found: the user can look at another place without losing the phone's. Used on the main thread.
 */
final class CurrentPlace {
    private long id;
    private String name;
    private double latitude;
    private double longitude;
    private String country = "";
    private String region = "";
    private boolean fromPhone;
    private String notice;

    private double phoneLatitude = Double.NaN;
    private double phoneLongitude = Double.NaN;
    private double phoneDeclination = Double.NaN;
    private String phoneCountry = "";
    private String phoneName;
    private JSONObject phoneWeather;

    /** The saved place's id, or 0 for the phone's position. */
    long id() { return id; }
    String name() { return name; }
    double latitude() { return latitude; }
    double longitude() { return longitude; }
    /** Country code, or empty while unknown. */
    String country() { return country; }
    /** Administrative region, or empty while unknown. */
    String region() { return region; }
    /** Whether the shown place is the phone's position. */
    boolean fromPhone() { return fromPhone; }
    /** Why this place is shown instead of the phone's, or null. */
    String notice() { return notice; }

    /** The phone's last position, or NaN while unknown. */
    double phoneLatitude() { return phoneLatitude; }
    double phoneLongitude() { return phoneLongitude; }
    /** Magnetic declination at the phone, or NaN while unknown. */
    double phoneDeclination() { return phoneDeclination; }
    String phoneCountry() { return phoneCountry; }
    /** The name of the phone's position, or null until it is resolved. */
    String phoneName() { return phoneName; }
    /** Current conditions at the phone, or null. */
    JSONObject phoneWeather() { return phoneWeather; }

    boolean inItaly() {
        return "IT".equalsIgnoreCase(country);
    }

    /** Shows a chosen place; {@code notice} says why, when the user did not ask for it. */
    void select(SelectedPlace selected, String notice) {
        id = selected.id();
        name = selected.name();
        latitude = selected.latitude();
        longitude = selected.longitude();
        country = selected.country();
        region = selected.region();
        fromPhone = false;
        this.notice = notice;
    }

    /** Shows the phone's position, called {@code temporaryName} until its name is resolved. */
    void usePhone(PhoneLocation.Fix fix, String temporaryName) {
        select(new SelectedPlace(0, temporaryName, fix.latitude(), fix.longitude(), "", ""), null);
        fromPhone = true;
        phoneLatitude = fix.latitude();
        phoneLongitude = fix.longitude();
        phoneDeclination = fix.declination();
        phoneCountry = "";
        phoneName = null;
        phoneWeather = null;
    }

    /** Moves to the observer of a notification, before any forecast is loaded. */
    void observeFrom(double latitude, double longitude) {
        this.latitude = latitude;
        this.longitude = longitude;
    }

    void setPhoneWeather(JSONObject weather) {
        phoneWeather = weather;
    }

    /** Whether a name, country or region is missing and has to be looked up from the coordinates. */
    boolean needsResolving() {
        return (fromPhone && phoneName == null) || country.isEmpty() || (inItaly() && region.isEmpty());
    }

    /** Whether the place is still the one a lookup was started for. */
    boolean isAt(double latitude, double longitude, boolean fromPhone) {
        return this.fromPhone == fromPhone && this.latitude == latitude && this.longitude == longitude;
    }

    /** Adds what was looked up; only the phone's position takes its name from there. */
    void resolved(PhoneLocation.Place found) {
        if (found.country() != null) {
            country = found.country();
            if (fromPhone) phoneCountry = country;
            if (found.region() != null) region = found.region();
        }
        if (namesPhone(found)) {
            name = found.name();
            phoneName = name;
        }
    }

    boolean namesPhone(PhoneLocation.Place found) {
        return fromPhone && found.name() != null && !found.name().trim().isEmpty();
    }

    void save(Bundle state) {
        state.putString("forecastPlace", name);
        state.putDouble("forecastLatitude", latitude);
        state.putDouble("forecastLongitude", longitude);
        state.putString("forecastCountry", country);
        state.putBoolean("forecastUsesGps", fromPhone);
        state.putString("forecastLocationNotice", notice);
        state.putDouble("phoneDeclination", phoneDeclination);
        state.putLong("selectedPlaceId", id);
        state.putDouble("deviceLatitude", phoneLatitude);
        state.putDouble("deviceLongitude", phoneLongitude);
        state.putString("deviceCountry", phoneCountry);
    }

    /** Restores a saved place; returns false when {@code state} holds none. The region is looked up again. */
    boolean restore(Bundle state) {
        if (state == null || !state.containsKey("forecastPlace")) return false;
        name = state.getString("forecastPlace");
        latitude = state.getDouble("forecastLatitude");
        longitude = state.getDouble("forecastLongitude");
        country = state.getString("forecastCountry", "");
        region = "";
        fromPhone = state.getBoolean("forecastUsesGps");
        notice = state.getString("forecastLocationNotice");
        phoneDeclination = state.getDouble("phoneDeclination", Double.NaN);
        id = state.getLong("selectedPlaceId");
        phoneLatitude = state.getDouble("deviceLatitude", Double.NaN);
        phoneLongitude = state.getDouble("deviceLongitude", Double.NaN);
        phoneCountry = state.getString("deviceCountry", "");
        return true;
    }
}
