package it.skynow.app;

import it.skynow.app.seismic.EarthquakePreferences;
import it.skynow.app.ui.DisplayPreferences;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SettingRow;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;

import it.skynow.app.update.GitHubUpdates;
import it.skynow.app.astronomy.AuroraForecast;
import it.skynow.app.astronomy.HorizonsDistance;
import it.skynow.app.astronomy.OrbitalApsides;
import it.skynow.app.astronomy.PlanetFacts;
import it.skynow.app.maps.SatelliteImagery;
import it.skynow.app.notifications.AlertSwitch;
import it.skynow.app.notifications.AstronomyEventAlerts;
import it.skynow.app.notifications.CalendarEventAlerts;
import it.skynow.app.notifications.IssAlerts;
import it.skynow.app.notifications.AuroraAlerts;
import it.skynow.app.notifications.EarthquakeAlerts;
import it.skynow.app.notifications.WeatherAlerts;
import it.skynow.app.seismic.EarthquakeFeed;
import it.skynow.app.seismic.SeismogramActivity;
import it.skynow.app.weather.WeatherIconStyle;

public final class SettingsActivity extends Activity {
    static final String PREFERENCES_FILE = "preferencesFile";
    private SharedPreferences preferences;
    private ScrollView overview;
    private int overviewOffset;
    private boolean inSubpage;
    private TextView exactAlarmStatus;
    private TextView backgroundSummary;
    private TextView backgroundStatus;
    private static final int ISS_PERMISSION = 1;

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(SkyTheme.withPreference(base));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        preferences = getSharedPreferences(getIntent().getStringExtra(PREFERENCES_FILE), MODE_PRIVATE);
        setResult(RESULT_OK);
        SkyTheme.applySystemBars(this);

        showOverview();
    }

    private void showOverview() {
        inSubpage = false;
        exactAlarmStatus = null;
        backgroundStatus = null;
        View screen = getLayoutInflater().inflate(R.layout.activity_settings, null);
        bindHeader(screen, getString(R.string.settings));
        overview = screen.findViewById(R.id.settings_scroll);
        roundSections(screen);

        choice(screen, R.id.setting_theme, new String[]{
                getString(R.string.theme_system), getString(R.string.theme_light), getString(R.string.theme_dark)
        }, () -> SkyTheme.preference(this), index -> {
            SkyTheme.savePreference(this, index);
            recreate();
        });
        choice(screen, R.id.setting_language, new String[]{
                getString(R.string.theme_system), getString(R.string.language_italian), getString(R.string.language_english)
        }, () -> SkyLanguage.preference(this), index -> {
            SkyLanguage.savePreference(this, index);
            recreate();
        });
        choice(screen, R.id.setting_weather_icons,
                new String[]{getString(R.string.weather_icons_filled), getString(R.string.weather_icons_outline)},
                () -> WeatherIconStyle.outline(this) ? 1 : 0,
                index -> WeatherIconStyle.saveOutline(this, index == 1));
        // In the order of MapStyle.NAMES.
        choice(screen, R.id.setting_map_style, new String[]{getString(R.string.map_style_standard),
                getString(R.string.map_style_soft), getString(R.string.map_style_gray)},
                () -> it.skynow.app.maps.MapStyle.preference(this),
                index -> it.skynow.app.maps.MapStyle.savePreference(this, index));
        choice(screen, R.id.setting_light_map_in_dark_theme,
                new String[]{getString(R.string.map_dark_tiles), getString(R.string.map_light_tiles)},
                () -> it.skynow.app.maps.MapStyle.lightInDarkTheme(this) ? 1 : 0,
                index -> it.skynow.app.maps.MapStyle.saveLightInDarkTheme(this, index == 1));
        choice(screen, R.id.setting_clock, new String[]{getString(R.string.clock_12), getString(R.string.clock_24)},
                () -> preferences.getBoolean(DisplayPreferences.CLOCK_24, true) ? 1 : 0,
                index -> preferences.edit().putBoolean(DisplayPreferences.CLOCK_24, index == 1).apply());

        choice(screen, R.id.setting_temperature, new String[]{getString(R.string.celsius), getString(R.string.fahrenheit), getString(R.string.kelvin)},
                () -> DisplayPreferences.temperatureUnit(preferences),
                index -> preferences.edit().putInt(DisplayPreferences.TEMPERATURE_UNIT, index).apply());
        choice(screen, R.id.setting_decimal_now,
                new String[]{getString(R.string.current_temperature_decimal), getString(R.string.current_temperature_whole)},
                () -> preferences.getBoolean(DisplayPreferences.DECIMAL_NOW, true) ? 0 : 1,
                index -> preferences.edit().putBoolean(DisplayPreferences.DECIMAL_NOW, index == 0).apply());
        choice(screen, R.id.setting_wind, Formats.WIND_UNITS,
                () -> preferences.getInt(DisplayPreferences.WIND_UNIT, 0), index -> preferences.edit().putInt(DisplayPreferences.WIND_UNIT, index).apply());
        choice(screen, R.id.setting_pressure, Formats.PRESSURE_UNITS,
                () -> preferences.getInt(DisplayPreferences.PRESSURE_UNIT, 0), index -> preferences.edit().putInt(DisplayPreferences.PRESSURE_UNIT, index).apply());

        subpage(screen, R.id.setting_quake_radius, getString(R.string.earthquake_radius_value,
                EarthquakePreferences.radius(preferences)), this::addEarthquakeRadius);
        subpage(screen, R.id.setting_quake_magnitude, EarthquakePreferences.magnitudeText(this,
                EarthquakePreferences.minimumMagnitude(preferences)), this::addEarthquakeMagnitude);

        String[] options = {getString(R.string.iss_alert_off), getString(R.string.iss_alert_at_start),
                getString(R.string.iss_alert_lead, 5), getString(R.string.iss_alert_lead, 10),
                getString(R.string.iss_alert_lead, 15)};
        subpage(screen, R.id.setting_iss, options[IssAlerts.chosen(this)], panel -> {
            addExactAlarmSetting(panel);
            addChoices(panel, options, () -> IssAlerts.chosen(this), index -> {
                IssAlerts.setOption(this, index);
                if (index != 0) allowAstronomyNotifications();
            });
        });
        String[] eventOptions = {options[0], getString(R.string.astronomy_alert_at_start), getString(R.string.iss_alert_lead, 15),
                getString(R.string.astronomy_alert_hour_before), getString(R.string.astronomy_alert_day_before)};
        int[] eventRows = {R.id.setting_solar_eclipse, R.id.setting_lunar_eclipse, R.id.setting_transit,
                R.id.setting_conjunction, R.id.setting_opposition, R.id.setting_shower,
                R.id.setting_occultation};
        for (AstronomyEventAlerts.Kind kind : AstronomyEventAlerts.Kind.values()) {
            subpage(screen, eventRows[kind.ordinal()], eventOptions[AstronomyEventAlerts.chosen(this, kind)], panel -> {
                addExactAlarmSetting(panel);
                addChoices(panel, eventOptions, () -> AstronomyEventAlerts.chosen(this, kind), index -> {
                    AstronomyEventAlerts.setOption(this, kind, index);
                    if (index != 0) allowAstronomyNotifications();
                });
            });
        }
        subpage(screen, R.id.setting_calendar_alerts, null, panel -> addCalendarSettings(panel, eventOptions));
        choice(screen, R.id.setting_aurora,
                new String[]{getString(R.string.aurora_alert_off), getString(R.string.aurora_alert_on)},
                () -> AuroraAlerts.chosen(this) ? 1 : 0, index -> {
                    AuroraAlerts.setEnabled(this, index != 0);
                    if (index != 0) allowAstronomyNotifications();
                });
        choice(screen, R.id.setting_weather_alerts,
                new String[]{getString(R.string.weather_alert_off), getString(R.string.weather_alert_yellow),
                        getString(R.string.weather_alert_orange), getString(R.string.weather_alert_red)},
                () -> WeatherAlerts.chosen(this), index -> {
                    WeatherAlerts.setOption(this, index);
                    if (index != 0) allowAstronomyNotifications();
                });
        choice(screen, R.id.setting_quake_alerts,
                new String[]{getString(R.string.earthquake_alert_off), getString(R.string.earthquake_alert_on)},
                () -> EarthquakeAlerts.chosen(this) ? 1 : 0, index -> {
                    EarthquakeAlerts.setEnabled(this, index != 0);
                    if (index != 0) allowAstronomyNotifications();
                });
        View[] alertRows = new View[eventRows.length + 5];
        for (int i = 0; i < eventRows.length; i++) alertRows[i] = screen.findViewById(eventRows[i]);
        alertRows[eventRows.length] = screen.findViewById(R.id.setting_iss);
        alertRows[eventRows.length + 1] = screen.findViewById(R.id.setting_weather_alerts);
        alertRows[eventRows.length + 2] = screen.findViewById(R.id.setting_calendar_alerts);
        alertRows[eventRows.length + 3] = screen.findViewById(R.id.setting_aurora);
        alertRows[eventRows.length + 4] = screen.findViewById(R.id.setting_quake_alerts);
        ((SettingRow) screen.findViewById(R.id.setting_all_alerts)).setSwitch(AlertSwitch.isOn(this), on -> {
            AlertSwitch.set(this, on);
            enable(alertRows, on);
            if (on) allowAstronomyNotifications();
        });
        enable(alertRows, AlertSwitch.isOn(this));
        backgroundSummary = subpage(screen, R.id.setting_background, "", this::addBackgroundSettings);
        updateBackgroundStatus();
        bindCache(screen.findViewById(R.id.setting_clear_cache), 0);
        subpage(screen, R.id.setting_about, null, this::showAbout);
        subpage(screen, R.id.setting_credits, null, this::addCredits);
        setContentView(screen);
        overview.post(() -> overview.scrollTo(0, overviewOffset));
    }

    /** Rows that are off keep showing their choice, dimmed, and cannot be opened. */
    private static void enable(View[] rows, boolean enabled) {
        for (View row : rows) {
            row.setEnabled(enabled);
            row.setAlpha(enabled ? 1 : .4f);
        }
    }

    /** Shows the size of the cache, after removing what is left from before {@code clearedAt}. */
    private void bindCache(SettingRow row, long clearedAt) {
        Context app = getApplicationContext();
        new Thread(() -> {
            AppCache.sweep(app.getCacheDir(), clearedAt);
            long bytes = AppCache.size(app);
            row.post(() -> showCache(row, bytes));
        }).start();
    }

    private void showCache(SettingRow row, long bytes) {
        String size = android.text.format.Formatter.formatShortFileSize(this, bytes);
        row.setValue(size);
        row.onClick(() -> new android.app.AlertDialog.Builder(this).setTitle(R.string.clear_cache)
                .setMessage(getString(R.string.clear_cache_confirm, size))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.clear_cache_delete, (dialog, which) -> {
                    AppCache.clear(this);
                    android.widget.Toast.makeText(this, R.string.cache_cleared, android.widget.Toast.LENGTH_SHORT).show();
                    long now = System.currentTimeMillis();
                    // The engine deletes its files a moment later; then the leftovers go.
                    row.postDelayed(() -> bindCache(row, now), 1000);
                }).show());
        row.setEnabled(bytes > 0);
    }

    private void back() {
        if (inSubpage) showOverview();
        else finish();
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        back();
    }

    private void addCalendarSettings(LinearLayout panel, String[] eventOptions) {
        addExactAlarmSetting(panel);
        LinearLayout rows = (LinearLayout) getLayoutInflater().inflate(R.layout.settings_section, panel, false);
        rows.setClipToOutline(true);
        panel.addView(rows);
        for (CalendarEventAlerts.Kind kind : CalendarEventAlerts.Kind.values()) {
            String[] options = eventOptions;
            SettingRow row = new SettingRow(this).setTitle(kind.title).showArrow(true)
                    .setValue(options[CalendarEventAlerts.chosen(this, kind)]);
            row.onClick(() -> new android.app.AlertDialog.Builder(this).setTitle(kind.title)
                    .setSingleChoiceItems(options, CalendarEventAlerts.chosen(this, kind), (dialog, index) -> {
                        CalendarEventAlerts.setOption(this, kind, index);
                        row.setValue(options[index]);
                        dialog.dismiss();
                        if (index != 0) allowAstronomyNotifications();
                    }).setNegativeButton(android.R.string.cancel, null).show());
            rows.addView(row);
        }
    }

    private void addExactAlarmSetting(LinearLayout panel) {
        if (android.os.Build.VERSION.SDK_INT < 31) return;
        SettingRow exact = new SettingRow(this);
        exactAlarmStatus = exact.title();
        updateExactAlarmStatus();
        exact.onClick(() -> startActivity(new Intent(
                android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:" + getPackageName()))));
        panel.addView(exact);
    }

    /** Battery optimisation and vendor power managers can hold back alarms until an event is over. */
    private void addBackgroundSettings(LinearLayout panel) {
        View page = getLayoutInflater().inflate(R.layout.settings_background, panel, false);
        roundSections(page);
        panel.addView(page);
        SettingRow battery = page.findViewById(R.id.background_battery);
        backgroundStatus = battery.title();
        battery.onClick(() -> {
            if (ignoresBatteryOptimizations()) {
                startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } else {
                startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + getPackageName())));
            }
        });
        // Xiaomi (MIUI and HyperOS) keeps autostart in its own security app, not in the app info page.
        Intent autostart = new Intent().setComponent(new android.content.ComponentName("com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity"));
        if (autostart.resolveActivity(getPackageManager()) != null) {
            SettingRow row = page.findViewById(R.id.background_autostart);
            row.setVisibility(View.VISIBLE);
            row.onClick(() -> {
                try {
                    startActivity(autostart);
                } catch (RuntimeException error) {
                    openAppSettings();
                }
            });
        }
        ((SettingRow) page.findViewById(R.id.background_app_settings)).onClick(this::openAppSettings);
        updateBackgroundStatus();
    }

    private void openAppSettings() {
        startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName())));
    }

    private boolean ignoresBatteryOptimizations() {
        return getSystemService(android.os.PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
    }

    private void updateBackgroundStatus() {
        boolean unrestricted = ignoresBatteryOptimizations();
        if (backgroundSummary != null) {
            backgroundSummary.setText(unrestricted ? R.string.background_unrestricted : R.string.background_optimized);
        }
        if (backgroundStatus != null) {
            backgroundStatus.setText(unrestricted ? R.string.battery_optimization_off : R.string.battery_optimization_turn_off);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        updateExactAlarmStatus();
        updateBackgroundStatus();
    }

    private void updateExactAlarmStatus() {
        if (exactAlarmStatus == null) return;
        exactAlarmStatus.setText(IssAlerts.canScheduleExactly(this)
                ? R.string.astronomy_alert_exact_allowed : R.string.astronomy_alert_exact_enable);
    }

    private void allowAstronomyNotifications() {
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, ISS_PERMISSION);
        }
    }

    private void bindHeader(View screen, CharSequence heading) {
        View header = screen.findViewById(R.id.settings_header);
        ((TextView) header.findViewById(R.id.header_title)).setText(heading);
        View back = header.findViewById(R.id.header_back);
        back.setContentDescription(getString(R.string.settings_back));
        back.setOnClickListener(view -> back());
    }

    /** Clips the rows' ripples to the rounded corners of each settings section. */
    private static void roundSections(View view) {
        if ("section".equals(view.getTag())) view.setClipToOutline(true);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) roundSections(group.getChildAt(i));
        }
    }

    private void choice(View screen, int row, String[] values, IntSupplier selected, IntConsumer save) {
        subpage(screen, row, values[selected.getAsInt()], panel -> addChoices(panel, values, selected, save));
    }

    /** Shows {@code value} on the overview row and opens a page filled by {@code populate} when it is tapped. */
    private TextView subpage(View screen, int id, String value, Consumer<LinearLayout> populate) {
        SettingRow row = screen.findViewById(id);
        row.setValue(value);
        row.onClick(() -> {
            overviewOffset = overview.getScrollY();
            inSubpage = true;
            View page = getLayoutInflater().inflate(R.layout.settings_page, null);
            bindHeader(page, row.title().getText());
            populate.accept(page.findViewById(R.id.settings_panel));
            setContentView(page);
        });
        return row.findViewById(R.id.row_value);
    }

    private void addChoices(LinearLayout panel, String[] values, IntSupplier selected, IntConsumer save) {
        RadioGroup options = new RadioGroup(this);
        options.setOrientation(RadioGroup.VERTICAL);
        for (String value : values) {
            RadioButton option = (RadioButton) getLayoutInflater().inflate(R.layout.settings_choice, options, false);
            option.setId(View.generateViewId());
            option.setText(value);
            options.addView(option);
        }
        options.check(options.getChildAt(selected.getAsInt()).getId());
        options.setOnCheckedChangeListener((group, checkedId) -> {
            int index = group.indexOfChild(group.findViewById(checkedId));
            if (index >= 0 && index != selected.getAsInt()) save.accept(index);
        });
        panel.addView(options);
    }

    private void addEarthquakeRadius(LinearLayout panel) {
        int step = EarthquakePreferences.RADIUS_STEP_KM;
        addSlider(panel, R.string.earthquake_radius, 1, EarthquakePreferences.MAX_RADIUS / step,
                EarthquakePreferences.radius(preferences) / step,
                position -> getString(R.string.earthquake_radius_value, position * step),
                position -> preferences.edit().putInt(EarthquakePreferences.RADIUS_KEY, position * step).apply());
    }

    private void addEarthquakeMagnitude(LinearLayout panel) {
        double step = EarthquakePreferences.MAGNITUDE_STEP;
        addSlider(panel, R.string.earthquake_minimum_magnitude, 0, (int) (EarthquakePreferences.MAX_MAGNITUDE / step),
                (int) Math.round(EarthquakePreferences.minimumMagnitude(preferences) / step),
                position -> EarthquakePreferences.magnitudeText(this, position * step),
                position -> EarthquakePreferences.saveMinimumMagnitude(preferences, position * step));
    }

    private void addSlider(LinearLayout panel, int title, int min, int max, int position, IntFunction<String> text, IntConsumer save) {
        View page = getLayoutInflater().inflate(R.layout.settings_slider, panel, false);
        panel.addView(page);
        SettingRow row = page.findViewById(R.id.slider_row);
        SeekBar slider = page.findViewById(R.id.slider);
        row.title().setText(title);
        row.title().setLabelFor(slider.getId());
        slider.setMin(min);
        slider.setMax(max);
        slider.setProgress(position);
        slider.setKeyProgressIncrement(1);
        row.setValue(text.apply(position));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar view, int progress, boolean fromUser) {
                row.setValue(text.apply(progress));
                if (fromUser) save.accept(progress);
            }
            @Override public void onStartTrackingTouch(SeekBar view) {}
            @Override public void onStopTrackingTouch(SeekBar view) {}
        });
    }

    private void showAbout(LinearLayout panel) {
        View card = getLayoutInflater().inflate(R.layout.settings_about, panel, false);
        panel.addView(card);
        Locale locale = Locale.forLanguageTag(getString(R.string.app_language_tag));
        String date = LocalDate.parse(getString(R.string.sky_version_date))
                .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale));
        ((TextView) card.findViewById(R.id.about_version))
                .setText(getString(R.string.app_version, getString(R.string.sky_version_name), date));
        ((TextView) card.findViewById(R.id.about_author))
                .setText(getString(R.string.app_author, "Francesco Betti Sorbelli"));
        if (getResources().getBoolean(R.bool.check_for_release_updates)) {
            SettingRow updates = card.findViewById(R.id.about_updates);
            updates.setVisibility(View.VISIBLE);
            updates.onClick(() -> GitHubUpdates.checkManually(this));
        }
    }

    private void addCredits(LinearLayout panel) {
        LinearLayout links = (LinearLayout) getLayoutInflater().inflate(R.layout.settings_section, panel, false);
        links.setClipToOutline(true);
        panel.addView(links);
        addCredit(links, R.string.weather_data, "https://open-meteo.com/");
        addCredit(links, R.string.place_search_credit, "https://open-meteo.com/en/docs/geocoding-api");
        addCredit(links, R.string.warning_credit, "https://meteoalarm.org/");
        addCredit(links, R.string.warning_umbria_credit, "https://cfumbria.regione.umbria.it/");
        addCredit(links, R.string.radar_credit, "https://mappe.protezionecivile.gov.it/it/mappe-e-dashboard-rischi/piattaforma-radar/");
        addCredit(links, R.string.map_tiles_credit, "https://www.openstreetmap.org/copyright");
        addCredit(links, R.string.leaflet_credit, "https://leafletjs.com/");
        addCredit(links, R.string.aurora_credit, AuroraForecast.MAP);
        addCredit(links, R.string.air_quality_credit, "https://open-meteo.com/en/docs/air-quality-api");
        addCredit(links, R.string.air_quality_map_credit, "https://open-meteo.com/en/docs/air-quality-api");
        addCredit(links, R.string.air_quality_eea_credit, "https://airindex.eea.europa.eu/AQI/");
        addCredit(links, R.string.satellite_credit, SatelliteImagery.EUMETSAT);
        addCredit(links, R.string.satellite_mosaic_credit, SatelliteImagery.SOURCE);
        addCredit(links, R.string.earthquake_credit, EarthquakeFeed.SOURCE);
        addCredit(links, R.string.earthquake_emsc_credit, EarthquakeFeed.Catalog.EMSC.website);
        addCredit(links, R.string.earthquake_usgs_credit, EarthquakeFeed.Catalog.USGS.website);
        addCredit(links, R.string.seismogram_credit, SeismogramActivity.SOURCE);
        addCredit(links, R.string.faults_credit, "https://ithaca.isprambiente.it/");
        addCredit(links, R.string.time_zones_credit, "https://www.naturalearthdata.com/downloads/10m-cultural-vectors/timezones/");
        addCredit(links, R.string.reverse_geocoding_credit, "https://nominatim.org/");
        addCredit(links, R.string.iss_credit, "https://www.amsat.org/keplerian-elements/");
        addCredit(links, R.string.iss_facts_credit, "https://www.nasa.gov/international-space-station/space-station-facts-and-figures/");
        addCredit(links, R.string.magnetic_credit, "https://www.ncei.noaa.gov/products/international-geomagnetic-reference-field");
        addCredit(links, R.string.peaks_credit, "https://www.openstreetmap.org/copyright");
        addCredit(links, R.string.towns_credit, "https://www.geonames.org/");
        addCredit(links, R.string.ground_credit, "https://registry.opendata.aws/terrain-tiles/");
        addCredit(links, R.string.land_credit, "https://www.naturalearthdata.com/downloads/110m-physical-vectors/");
        addCredit(links, R.string.sgp4_credit, "https://github.com/aholinch/sgp4");
        addCredit(links, R.string.positions_credit, "https://www.stjarnhimlen.se/comp/ppcomp.html");
        addCredit(links, R.string.sky_events_credit, "https://github.com/cosinekitty/astronomy");
        addCredit(links, R.string.showers_credit, "https://www.imo.net/resources/calendar/");
        addCredit(links, R.string.eclipse_data, "https://eclipse.gsfc.nasa.gov/LEcat5/LEcatalog.html");
        addCredit(links, R.string.solar_eclipse_credit, "https://eclipse.gsfc.nasa.gov/SEcat5/beselm.html");
        addCredit(links, R.string.transit_credit, "https://eclipse.gsfc.nasa.gov/transit/transit.html");
        addCredit(links, R.string.seasons_credit, "https://aa.usno.navy.mil/data/Earth_Seasons");
        addCredit(links, R.string.orbital_apsides_credit, OrbitalApsides.SOURCE);
        addCredit(links, R.string.distance_credit, HorizonsDistance.SOURCE);
        addCredit(links, R.string.planet_facts_credit, PlanetFacts.SOURCE);
        addCredit(links, R.string.star_distances_credit, it.skynow.app.astronomy.BrightStar.DISTANCES);
        addCredit(links, R.string.star_magnitudes_credit, it.skynow.app.astronomy.BrightStar.MAGNITUDES);
        addCredit(links, R.string.planet_moons_credit, PlanetFacts.MOONS_SOURCE);
        addCredit(links, R.string.font_credit, "https://github.com/googlefonts/roboto-classic");
    }

    private void addCredit(LinearLayout links, int title, String url) {
        links.addView(new SettingRow(this).setTitle(title).setUrl(url));
    }
}
