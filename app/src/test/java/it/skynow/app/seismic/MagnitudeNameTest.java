package it.skynow.app.seismic;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class MagnitudeNameTest {
    @Test public void catalogSpellingsBecomeTheUsualOnes() {
        String[][] names = {{"ml", "ML"}, {"ML", "ML"}, {"mww", "Mww"}, {"MW", "Mw"}, {"Mw", "Mw"}, {"mb", "mb"}, {"MB", "mb"},
                {"mb_lg", "mb_lg"}, {"md", "Md"}, {"m", "M"}, {"", "M"}};
        for (String[] name : names) assertEquals(name[1], EarthquakeFeed.Event.magnitudeName(name[0]));
    }
}
