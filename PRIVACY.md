# Privacy Policy

Last updated: December 28, 2026

Dark Hour Android app (the "application") is a free and open-source Android application for inspecting
sleep, circadian timing, and schedule alignment from Health Connect sleep data.

This policy applies to the Android application published under the package name
`one.aozora.darkhour`.

Source code: https://github.com/Aozora7/darkhour-android

Privacy contact: aozora@aozora.one

## Summary

- No account is required.
- No internet permission is requested.
- No ads are shown.
- No analytics, telemetry, crash reporting, or tracking SDKs are included.
- No sleep data is uploaded to a server.
- No sleep data is sold or shared with third parties.
- Health Connect sleep data is read only after the user grants the relevant
  Android permissions.
- When supported by the device's Health Connect provider, selected sleep export
  files can be processed locally and their sleep sessions written to Health
  Connect only after the user grants the required Health Connect permissions.
- Selected import files are not uploaded or retained by the application.
- The user can export selected Health Connect sleep records to a local JSON
  document chosen through Android's system file picker, or export a rendered
  PNG image (actogram and, optionally, statistics, forecast, and schedules) to
  a local file or Android's system share sheet. Exported files are not uploaded
  by the application.

## Data The Application Accesses

If the user grants permission, the application reads sleep sessions and sleep
stage intervals from Health Connect. This includes sleep timing and, when
available, stage information such as awake, light, deep, and REM sleep.

The application only accesses the Health Connect data needed for its sleep,
circadian, and schedule-alignment features.

When the device's Health Connect provider supports historical data access
(Android 14 and later, and supported Health Connect app versions on Android
9–13), the user can choose one or more sleep export files with Android's system
file picker. The application reads only files the user selects, detects
supported sleep export formats from their contents (Fitbit JSON, Google Health
API JSON, Plees Tracker CSV, and Dark Hour Health Connect JSON), and extracts
sleep sessions, stage intervals, notes, source identifiers, timestamps, and
available device or platform metadata needed to create Health Connect sleep
records. File import and owned-record deletion are not offered when the Health
Connect provider lacks historical data support.

When the user chooses to export JSON data, the application reads sleep records
for the selected dates and source applications. The exported JSON document can
include sleep times, stages, titles, notes, source package names, Health
Connect record identifiers and versions, recording method, and available device
metadata.

When the user chooses to export an image, the application reads sleep records
for the selected dates and renders an actogram PNG—optionally including
calculated sleep and circadian statistics, circadian forecast, and enabled
local schedule entries—using the user's current theme and display options.

## How Data Is Used

The application uses this data only to display the actogram, show sleep details,
calculate sleep, circadian, and periodogram statistics, and generate
user-requested exports.

By default, the application reads the recent Health Connect sleep range (30
days). Custom ranges and the all-available range read whatever sleep records
Health Connect currently allows. Where supported by Health Connect, the user
can optionally grant the additional Health Connect history permission so older
sleep records from other applications can also be shown and analyzed.

When the user starts a file import and grants the required Health Connect
permissions (sleep read and sleep write on Android 14+, plus history access on
Android 9–13), the application writes supported sleep sessions to Health
Connect. Source-provided record identifiers are stored as Health Connect client
record identifiers so re-importing the same source record can update it instead
of creating another copy. The selected source files and parsed exports are
processed locally and are not copied into the application's private storage.

JSON exports and saved PNG image exports are written only to the document
location selected by the user through Android's system file picker; the
application does not retain another copy. When the user chooses to share a PNG
image, the application writes a temporary PNG file to its private cache
directory so Android's system share sheet can grant temporary read-only access
to the receiving app selected by the user. Any resulting saved or shared file
is controlled by the user and may be shared, backed up, or synchronized by the
chosen document provider or receiving app according to that app's settings.

The application does not use sleep data for advertising, profiling, credit
decisions, insurance decisions, employment decisions, or any purpose unrelated to
showing the user's sleep and circadian information back to the user.

## Data Sharing

The application does not sell, rent, transfer, or share sleep data with third
parties on its own. Any exported JSON file or PNG image is created and shared
solely when explicitly initiated by the user through Android's system file
picker or system share sheet.

The application does not include advertising SDKs, analytics SDKs, telemetry
SDKs, crash reporting SDKs, or tracking SDKs.

The application does not request the Android `INTERNET` permission.

## Local Storage

The application stores preferences and schedule entries locally so settings are
restored the next time it opens. This local data may include:

- analysis settings, such as circadian model selection, whether naps are
  included, and forecast days;
- appearance settings, including theme mode, date and time format settings, and
  actogram day-of-week highlight colors;
- actogram display settings;
- statistics view preferences, including selected data scope, date range, and
  selected years;
- the selected Health Connect import range;
- user-created schedule entries, including labels, times, dates or days of
  week, optional active date bounds and exclusions, colors, and enabled state.

These preferences are stored in private application storage. They may leave the
device as part of standard Android app backup or device transfer features if the
user has enabled those operating-system features.

When the user shares an exported PNG image, a temporary PNG file is stored in
the application's private cache directory (`cache/shared_exports`) for the
system share sheet. It is excluded from standard app data backup and cleared
automatically before the next share and on application startup.

Health Connect remains the source of truth for sleep data. The application reads
sleep data from Health Connect and displays and analyzes it locally. Sleep
sessions imported from selected files are saved only to Health Connect, not to
the application's private storage. Health Connect controls its own storage,
backup, retention, permissions, and deletion behavior.

## Data Retention And Deletion

Sleep data read from Health Connect for display and analysis is retained only in
application memory while the application is running. It is cleared when the
application process ends, when Health Connect permission is missing, or when
Health Connect is refreshed with no available records.

Temporary PNG images created for sharing are deleted automatically before a new
image is shared and when the application starts, and can also be removed at any
time by clearing the application's cache in Android Settings.

Sleep sessions imported from files remain in Health Connect according to the
user's Health Connect settings and retention controls. When supported by the
device's Health Connect provider, the application provides a confirmed action
to delete all Health Connect sleep records owned by the current Dark Hour
application package. This action is irreversible and does not delete sleep
records owned by other applications.

The user can revoke permissions at any time from Android Settings or Health
Connect settings. After permissions are revoked, the application can no longer
access the revoked Health Connect data.

The user can also review or delete Health Connect data through Health Connect's
own controls.

Local preferences and schedule entries remain on the device until the user
changes them, clears application storage, uninstalls the application, or removes
restored backup data through Android system settings or backup controls.

## Security

The application relies on Android's system file picker, system share sheet
(temporary read-only `FileProvider` URI permissions), and Health Connect
permission controls to protect access to sleep data. Health Connect read and
write access is available only after the user grants the relevant permissions.
Export requires Health Connect read access and may require history access for
older dates; it does not require Health Connect write access.

Because the application works locally and does not upload sleep data to a
server, there is no cloud account or cloud sleep-data store operated by the
developer.

## Children

The application is not directed to children and is not designed for
child-directed use.

## Changes To This Policy

This privacy policy may be updated when the application changes how it accesses,
uses, stores, or shares data. The "Last updated" date above will be changed when
this policy is updated.

## Contact

For privacy questions, deletion requests, or security reports, use the project
issue tracker:

https://github.com/Aozora7/darkhour-android/issues
