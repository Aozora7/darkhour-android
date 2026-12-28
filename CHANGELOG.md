# Changelog

All notable user-facing changes to Dark Hour Android are documented in this file.
Keep each release section at most 500 characters so it fits Google Play's "What's new" limit.

## 1.5.2

- Redesigned PNG image export as a fullscreen flow with a live preview, dedicated width presets (Narrow, Standard, Wide), capped row-height slider, double-plot toggle, 180-day and 1-year range presets (defaulting to 180 days), and remembered export preferences
- Collapsed long empty tracking gaps into divider rows in exported actograms
- Improved data-gap handling in Stats summary averages and broke Yearly tau chart lines across multi-week gaps

## 1.5.1

- Added PNG image export and sharing in Settings for actograms (with optional circadian forecasts, schedules, and full Stats summary & charts) in your current Light or Dark theme
- Fixed Experimental circadian model forecast date alignment after trailing non-anchor sleeps
- Updated the app icon

## 1.5.0

- Added a new Experimental circadian model in Settings (Analysis -> Circadian model) designed to better track rapid period (tau) shifts, alternating free-running and entrained periods, and irregular sleep without overfitting individual records
- Classic remains the default model; switch between Classic and Experimental at any time to compare circadian overlays, forecasts, and tau trends

## 1.4.3

- Added pull-to-forecast mode on the actogram: pull past the future edge to browse up to 30 forecast days without leaving the chart
- Save the currently visible forecast horizon directly from forecast mode, or cancel (or press Back) to return to your saved forecast length

## 1.4.2

- Replaced the actogram date-column today highlight with a live current-time playhead needle and elapsed-day shading (skipping circadian night and forecast overlays)
- Added customizable day-of-week date-column highlights in Appearance settings (Weekends, None, or Custom per-day colors)

## 1.4.1

- Added optional start/end active dates and single-date or date-range exclusions for repeating weekly schedule entries
- Stopped schedule entries from expanding which dates render on the actogram
- Fixed actogram time-zone and daylight-saving offset alignment across calendar rows, including gap and forecast days
- Merged selection highlights for entries crossing the double-plot midnight boundary into a single continuous span

## 1.4.0

- Pinned the date range slider at the top of Stats so all metrics and charts update live as you adjust it
- Added stage-colored Sleep by day of week and Sleep by month bar charts (automatically excluding multi-day tracking gaps)
- Added 24-hour sleep profile (weekdays vs weekends) and Main sleep by bedtime charts
- Added Sleep stages, Sleep episodes per day, and Short sleep (<6h) summary cards
- Reorganized the Stats screen into clearer sections

## 1.3.0

- Added Light mode with a System / Light / Dark theme setting
- Fixed the green border on the Android 17 app icon and added themed icon support
- Moved actogram options to the top-left corner so it no longer covers sleep rows
- Updated Schedule time and date pickers and applied the ISO date/time format
- Made zooming, scrolling, and settings changes noticeably smoother
- Fixed recent-edge circadian smoothing, hidden overlay taps, and newer web export imports
