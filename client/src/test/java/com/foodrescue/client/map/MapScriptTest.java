package com.foodrescue.client.map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MapScriptTest {
    @Test void buildsACallWithEncodedArguments() {
        assertEquals("window.FoodRescueMap.setCenter(32.7940000, 34.9896000, 13)",
                MapScript.call("setCenter", 32.794, 34.9896, 13));
    }

    @Test void labelsCannotBreakOutOfTheString() {
        String evil = "Pizza\"); alert('x'); (\"";
        String js = MapScript.string(evil);
        assertEquals("\"Pizza\\\"); alert('x'); (\\\"\"", js);
        assertFalse(js.substring(1, js.length() - 1).matches(".*[^\\\\]\".*"), "no unescaped quote inside");
    }

    @Test void escapesBackslashesLineBreaksAndTags() {
        assertEquals("\"a\\\\b\\nc\\u003c/script\\u003e\"", MapScript.string("a\\b\nc</script>"));
        assertEquals("\"\\u2028\"", MapScript.string("\u2028"));
    }

    @Test void numbersUseADotWhateverTheLocale() {
        java.util.Locale previous = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(java.util.Locale.GERMANY);
            assertEquals("1.5000000", MapScript.literal(1.5));
        } finally {
            java.util.Locale.setDefault(previous);
        }
    }

    @Test void rejectsInvalidCoordinates() {
        assertTrue(MapScript.validCoordinates(32.79, 34.98));
        assertFalse(MapScript.validCoordinates(91, 0));
        assertFalse(MapScript.validCoordinates(0, -181));
        assertFalse(MapScript.validCoordinates(Double.NaN, 0));
        assertThrows(IllegalArgumentException.class, () -> MapScript.requireCoordinates(0, Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> MapScript.literal(Double.NaN));
    }

    @Test void nullBecomesJavaScriptNull() {
        assertEquals("window.FoodRescueMap.clearMarkers()", MapScript.call("clearMarkers"));
        assertEquals("null", MapScript.literal(null));
    }
}
