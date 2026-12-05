package home.station;

/** One celestial view: its texture and how it sits in the window (positions in 1920x1080 pixels). */
final class Body {
    final String name;
    final int disc;
    /** Sphere radius and centre height. A centre far below the window shows only the lit horizon. */
    final float radius, centerY;
    /** Seconds per turn, and the lean of the axis in degrees (toward the viewer, and sideways). */
    final float period, tip, roll;
    /** Atmosphere glow at the limb: colour, strength and width (in radii). */
    final float[] glow;
    final float glowStrength, glowWidth;
    final boolean emissive, rings;

    private Body(String name, int disc, float radius, float centerY, float period, float tip, float roll,
            int glowRgb, float glowStrength, float glowWidth, boolean emissive, boolean rings) {
        this.name = name;
        this.disc = disc;
        this.radius = radius;
        this.centerY = centerY;
        this.period = period;
        this.tip = tip;
        this.roll = roll;
        this.glow = new float[] {(glowRgb >> 16 & 255) / 255f, (glowRgb >> 8 & 255) / 255f, (glowRgb & 255) / 255f};
        this.glowStrength = glowStrength;
        this.glowWidth = glowWidth;
        this.emissive = emissive;
        this.rings = rings;
    }

    String asset() {
        return "bodies/" + name.toLowerCase(java.util.Locale.ROOT) + ".jpg";
    }

    private static Body horizon(String name, int disc, float period, float roll, int glow, float strength, float width) {
        return new Body(name, disc, 920, 1510, period, 12, roll, glow, strength, width, false, false);
    }

    /** The order the window cycles through. */
    static final Body[] ALL = {
        horizon("Earth", R.drawable.disc_earth, 420, 8, 0x4A9BFF, 0.95f, 0.016f),
        horizon("Moon", R.drawable.disc_moon, 600, -6, 0xFFFFFF, 0f, 0.01f),
        horizon("Mars", R.drawable.disc_mars, 440, 10, 0xFF9A6A, 0.35f, 0.010f),
        new Body("Jupiter", R.drawable.disc_jupiter, 760, 1330, 300, 10, 4, 0xE8C8A0, 0.25f, 0.010f, false, false),
        new Body("Saturn", R.drawable.disc_saturn, 200, 800, 300, 17, 9, 0xE8D8B0, 0.15f, 0.02f, false, true),
        horizon("Uranus", R.drawable.disc_uranus, 380, 30, 0x9FE8F0, 0.5f, 0.014f),
        horizon("Neptune", R.drawable.disc_neptune, 400, 12, 0x5C8CFF, 0.6f, 0.014f),
        horizon("Mercury", R.drawable.disc_mercury, 640, -8, 0xFFFFFF, 0f, 0.01f),
        horizon("Venus", R.drawable.disc_venus, 520, 5, 0xFFE2A8, 0.7f, 0.018f),
        new Body("Sun", R.drawable.disc_sun, 820, 1400, 520, 8, 6, 0xFF9A3C, 1.0f, 0.10f, true, false),
    };
}
