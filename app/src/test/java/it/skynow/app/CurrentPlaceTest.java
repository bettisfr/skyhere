package it.skynow.app;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

public class CurrentPlaceTest {
    private static final SelectedPlace ROLLA = new SelectedPlace(7, "Rolla", 37.95, -91.77, "US", "Missouri");
    private static final PhoneLocation.Fix FIX = new PhoneLocation.Fix(43.066, 12.548, 3.9);

    private static CurrentPlace atPhone() {
        CurrentPlace place = new CurrentPlace();
        place.usePhone(FIX, "Current location");
        return place;
    }

    @Test public void phonePositionIsNamedOnceResolved() {
        CurrentPlace place = atPhone();
        assertTrue(place.fromPhone());
        assertTrue(place.needsResolving());
        assertEquals("Current location", place.name());
        assertNull(place.phoneName());
        place.resolved(new PhoneLocation.Place("Bastia Umbra", "IT", "Umbria"));
        assertEquals("Bastia Umbra", place.name());
        assertEquals("Bastia Umbra", place.phoneName());
        assertEquals("IT", place.phoneCountry());
        assertTrue(place.inItaly());
        assertFalse(place.needsResolving());
    }

    @Test public void choosingAPlaceKeepsThePhonePosition() {
        CurrentPlace place = atPhone();
        place.resolved(new PhoneLocation.Place("Bastia Umbra", "IT", "Umbria"));
        place.setPhoneWeather(new JSONObject());
        place.select(ROLLA, null);
        assertFalse(place.fromPhone());
        assertEquals(7, place.id());
        assertEquals("Rolla", place.name());
        assertFalse(place.inItaly());
        assertEquals("Bastia Umbra", place.phoneName());
        assertEquals("IT", place.phoneCountry());
        assertEquals(43.066, place.phoneLatitude(), 0);
        assertEquals(3.9, place.phoneDeclination(), 0);
        assertNotNull(place.phoneWeather());
    }

    @Test public void aChosenPlaceKeepsItsNameWhenResolved() {
        CurrentPlace place = new CurrentPlace();
        place.select(new SelectedPlace(1, "Home", 43, 12, "", ""), "Location off");
        assertEquals("Location off", place.notice());
        assertTrue(place.needsResolving());
        place.resolved(new PhoneLocation.Place("Perugia", "IT", "Umbria"));
        assertEquals("Home", place.name());
        assertEquals("Umbria", place.region());
        assertNull(place.phoneName());
        assertEquals("", place.phoneCountry());
        assertFalse(place.needsResolving());
    }

    @Test public void incompleteLookupsKeepWhatIsKnown() {
        CurrentPlace place = atPhone();
        place.resolved(new PhoneLocation.Place(" ", "IT", null));
        assertEquals("Current location", place.name());
        assertEquals("", place.region());
        assertTrue(place.needsResolving());
        place.select(ROLLA, null);
        place.resolved(new PhoneLocation.Place("Rolla", null, "Elsewhere"));
        assertEquals("US", place.country());
        assertEquals("Missouri", place.region());
    }

    @Test public void aNewFixForgetsTheOldName() {
        CurrentPlace place = atPhone();
        place.resolved(new PhoneLocation.Place("Bastia Umbra", "IT", "Umbria"));
        place.setPhoneWeather(new JSONObject());
        place.usePhone(new PhoneLocation.Fix(41.9, 12.5, 4), "Current location");
        assertNull(place.phoneName());
        assertNull(place.phoneWeather());
        assertEquals("", place.phoneCountry());
        assertEquals("", place.region());
        assertNull(place.notice());
    }

    @Test public void lookupsForAnotherPlaceAreRecognised() {
        CurrentPlace place = atPhone();
        assertTrue(place.isAt(43.066, 12.548, true));
        assertFalse(place.isAt(43.066, 12.548, false));
        place.select(ROLLA, null);
        assertFalse(place.isAt(43.066, 12.548, true));
    }
}
