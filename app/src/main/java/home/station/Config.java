package home.station;

/** Everything a person might want to change. Edit, then run build-and-install.ps1. */
final class Config {
    /** Dock apps, left to right. An app that is not installed is skipped. */
    static final String[] DOCK_APPS = {
        "org.jellyfin.androidtv",
        "com.google.android.youtube.tv",
        "com.sony.dtv.tvx",
    };

    static final String CITY = "New York";
    static final double LATITUDE = 40.7128;
    static final double LONGITUDE = -74.0060;
    /** "fahrenheit" or "celsius". */
    static final String TEMPERATURE_UNIT = "fahrenheit";
    /** The clock's zone, set here so the clock is right whatever zone the TV itself is in. */
    static final String TIME_ZONE = "America/Chicago";

    /** Minutes each celestial view stays in the window. */
    static final int VIEW_MINUTES = 10;
    static final int WEATHER_REFRESH_MINUTES = 20;

    private Config() {}
}
