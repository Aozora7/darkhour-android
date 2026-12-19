package one.aozora.darkhour.ui.settings

import one.aozora.darkhour.data.settings.deserializeDayHighlightColors
import one.aozora.darkhour.data.settings.serializeDayHighlightColors
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.util.Locale

class DayOfWeekHighlightTest {
    @Test
    fun defaultSettingsHighlightWeekends() {
        val defaults = AppSettings().dayHighlights
        assertEquals(DayOfWeekHighlightMode.WEEKENDS, defaults.mode)
        assertEquals(
            mapOf(
                DayOfWeek.SATURDAY to DEFAULT_DAY_HIGHLIGHT_COLOR,
                DayOfWeek.SUNDAY to DEFAULT_DAY_HIGHLIGHT_COLOR,
            ),
            defaults.customColors,
        )
    }

    @Test
    fun serializeAndDeserializeDayHighlightColorsRoundTrips() {
        val empty = emptyMap<DayOfWeek, Long>()
        assertEquals("", empty.serializeDayHighlightColors())
        assertEquals(empty, "".deserializeDayHighlightColors())

        val defaults = DefaultCustomDayHighlightColors
        assertEquals(defaults, defaults.serializeDayHighlightColors().deserializeDayHighlightColors())

        val allDays = mapOf(
            DayOfWeek.SUNDAY to 0xFFFFC533L,
            DayOfWeek.MONDAY to 0xFF20E0B8L,
            DayOfWeek.TUESDAY to 0xFF34C759L,
            DayOfWeek.WEDNESDAY to 0xFF3FA9F5L,
            DayOfWeek.THURSDAY to 0xFFB794FFL,
            DayOfWeek.FRIDAY to 0xFFFF6FAEL,
            DayOfWeek.SATURDAY to 0xFFFF5A5FL,
        )
        val serialized = allDays.serializeDayHighlightColors()
        assertEquals(
            "1:ff20e0b8,2:ff34c759,3:ff3fa9f5,4:ffb794ff,5:ffff6fae,6:ffff5a5f,7:ffffc533",
            serialized,
        )
        assertEquals(allDays, serialized.deserializeDayHighlightColors())
    }

    @Test
    fun deserializeDayHighlightColorsIgnoresMalformedTokens() {
        val parsed = "1:ff3fa9f5,bad,8:ff00ff00,2:nothex,0:ff112233,7:ffffc533,3:ff34c759:extra"
            .deserializeDayHighlightColors()
        assertEquals(
            mapOf(
                DayOfWeek.MONDAY to 0xFF3FA9F5L,
                DayOfWeek.SUNDAY to 0xFFFFC533L,
            ),
            parsed,
        )
    }

    @Test
    fun formatDayHighlightSummaryAndColorNames() {
        assertEquals("No days highlighted", formatDayHighlightSummary(emptyMap(), Locale.US))
        assertEquals(
            "Every day",
            formatDayHighlightSummary(
                DayOfWeek.entries.associateWith { DEFAULT_DAY_HIGHLIGHT_COLOR },
                Locale.US,
            ),
        )
        assertEquals(
            "Mon, Wed, Sun",
            formatDayHighlightSummary(
                mapOf(
                    DayOfWeek.SUNDAY to DEFAULT_DAY_HIGHLIGHT_COLOR,
                    DayOfWeek.MONDAY to 0xFF3FA9F5L,
                    DayOfWeek.WEDNESDAY to 0xFFB794FFL,
                ),
                Locale.US,
            ),
        )
        assertEquals("Teal", dayHighlightColorName(DEFAULT_DAY_HIGHLIGHT_COLOR))
        assertEquals("Blue", dayHighlightColorName(0xFF3FA9F5L))
        assertEquals("Custom color", dayHighlightColorName(0xFF123456L))
    }
}
