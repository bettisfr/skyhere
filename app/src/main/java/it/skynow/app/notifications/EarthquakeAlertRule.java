package it.skynow.app.notifications;

/** Which earthquakes the background check alerts for, among those missing from its previous search. */
final class EarthquakeAlertRule {
    /** INGV can publish a first estimate some minutes after the event. */
    static final long PUBLICATION_DELAY_SECONDS = 20 * 60;

    /** Further than this the search is treated as moved; the phone's location drifts by far less. */
    static final double SAME_AREA_KM = 1;

    private EarthquakeAlertRule() {}

    /**
     * Whether a search covers no ground the previous one missed, give or take location drift: its centre
     * moved less than {@link #SAME_AREA_KM} and its radius did not grow.
     */
    static boolean sameArea(double previousLatitude, double previousLongitude, int previousRadiusKm,
                            double latitude, double longitude, int radiusKm) {
        if (!Double.isFinite(previousLatitude) || !Double.isFinite(previousLongitude) || radiusKm > previousRadiusKm) {
            return false;
        }
        double lat1 = Math.toRadians(previousLatitude);
        double lat2 = Math.toRadians(latitude);
        double dLat = lat2 - lat1;
        double dLon = Math.toRadians(longitude - previousLongitude);
        double h = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * 6371.0 * Math.asin(Math.min(1, Math.sqrt(h))) < SAME_AREA_KM;
    }

    /**
     * Whether an event absent from the previous search is new. Within the same area it is, even if INGV
     * published it late. After a real move or a wider radius, older events can enter the search, so only
     * events since the previous check count.
     */
    static boolean isNew(boolean sameArea, long eventSecond, long previousCheckSecond) {
        return sameArea || eventSecond > previousCheckSecond - PUBLICATION_DELAY_SECONDS;
    }
}
