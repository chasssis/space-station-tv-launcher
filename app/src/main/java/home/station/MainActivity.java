package home.station;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** The home screen. Laid out in code, in 1920x1080 pixels scaled to the real screen by px(). */
public final class MainActivity extends Activity {
    private static final String TAG = "StationHome";
    private static final int HUD_BLUE = 0xFF8CC4EA, WHITE = 0xFFF4F8FF, SHADOW = 0xB0000000;
    private static final int TILE = 88, TILE_GAP = 22;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable syncView = this::syncView;
    private final Runnable refreshWeather = this::refreshWeather;
    private final BroadcastReceiver tick = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateClock();
        }
    };

    private float unit;
    private Typeface mono, monoLight;
    private PlanetView planet;
    private TextView clock, date, weatherText, inView, tileLabel;
    private WeatherIcon weatherIcon;
    private LinearLayout dock;
    private ImageView nextDisc;
    private View nextTile, overlay;
    private GridView grid;
    private SharedPreferences prefs;
    /** Views skipped ahead with the "next" tile, on top of the clock's own ten-minute slots. */
    private int skipped;
    private long weatherAt;
    private boolean fetching;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        unit = getResources().getDisplayMetrics().widthPixels / 1920f;
        mono = getResources().getFont(R.font.mono);
        monoLight = getResources().getFont(R.font.mono_light);
        prefs = getSharedPreferences("station", MODE_PRIVATE);

        FrameLayout root = new FrameLayout(this);
        root.setClipChildren(false);

        planet = new PlanetView(this);
        root.addView(planet, match());

        ImageView frame = new ImageView(this);
        frame.setImageResource(R.drawable.frame);
        frame.setScaleType(ImageView.ScaleType.FIT_XY);
        root.addView(frame, match());

        root.addView(new Brackets(this), match());
        root.addView(buildHud(), at(Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, 176, 0, 0));

        inView = text(18, HUD_BLUE, mono, 0.22f);
        root.addView(inView, at(Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, 812, 0, 0));

        dock = new LinearLayout(this);
        dock.setClipChildren(false);
        root.addView(dock, at(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 0, 0, 58));

        tileLabel = text(20, 0xFF3F3B36, mono, 0.04f);
        tileLabel.setShadowLayer(0, 0, 0, 0);
        root.addView(tileLabel, at(Gravity.BOTTOM | Gravity.START, 0, 0, 0, 16));

        overlay = buildOverlay();
        root.addView(overlay, match());

        setContentView(root);

        String saved = prefs.getString("weather", null);
        if (saved != null) {
            String[] p = saved.split(",");
            showWeather(new Weather(Integer.parseInt(p[0]), Integer.parseInt(p[1]), "1".equals(p[2])));
        } else {
            weatherText.setText("—");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        planet.onResume();
        registerReceiver(tick, new IntentFilter(Intent.ACTION_TIME_TICK));
        buildDock();
        updateClock();
        syncView();
        refreshWeather();
    }

    @Override
    protected void onPause() {
        super.onPause();
        planet.onPause();
        unregisterReceiver(tick);
        handler.removeCallbacksAndMessages(null);
    }

    /** Home pressed while Home is showing: back to the dock. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        closeOverlay();
    }

    @Override
    public void onBackPressed() {
        closeOverlay();   // Home has nowhere to go back to.
    }

    // ---- Heads-up display -------------------------------------------------------------------------------

    private View buildHud() {
        LinearLayout hud = new LinearLayout(this);
        hud.setOrientation(LinearLayout.VERTICAL);
        hud.setGravity(Gravity.CENTER_HORIZONTAL);

        LinearLayout title = new LinearLayout(this);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.addView(rule(), new LinearLayout.LayoutParams(px(236), Math.max(1, px(2))));
        TextView station = text(19, HUD_BLUE, mono, 0.18f);
        station.setText("STATION TIME");
        LinearLayout.LayoutParams sp = wrap();
        sp.setMargins(px(22), 0, px(22), 0);
        title.addView(station, sp);
        title.addView(rule(), new LinearLayout.LayoutParams(px(236), Math.max(1, px(2))));
        hud.addView(title, wrap());

        clock = text(200, WHITE, mono, 0f);
        clock.setShadowLayer(px(24), 0, 0, 0x90000000);
        LinearLayout.LayoutParams cp = wrap();
        cp.setMargins(0, px(-14), 0, px(-18));
        hud.addView(clock, cp);

        date = text(34, WHITE, mono, 0f);
        hud.addView(date, wrap());

        TextView pass = text(18, HUD_BLUE, mono, 0.14f);
        pass.setText("NEXT PASS OVER");
        LinearLayout.LayoutParams pp = wrap();
        pp.setMargins(0, px(14), 0, px(20));
        hud.addView(pass, pp);

        LinearLayout weather = new LinearLayout(this);
        weather.setGravity(Gravity.CENTER_VERTICAL);
        TextView city = text(30, WHITE, mono, 0f);
        city.setText(Config.CITY + " · ");
        weather.addView(city, wrap());
        weatherIcon = new WeatherIcon(this);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(px(34), px(34));
        ip.setMargins(0, 0, px(10), 0);
        weather.addView(weatherIcon, ip);
        weatherText = text(30, WHITE, mono, 0f);
        weather.addView(weatherText, wrap());
        hud.addView(weather, wrap());
        return hud;
    }

    private View rule() {
        View line = new View(this);
        line.setBackgroundColor(0x668CC4EA);
        return line;
    }

    private void updateClock() {
        TimeZone zone = TimeZone.getTimeZone(Config.TIME_ZONE);
        SimpleDateFormat time = new SimpleDateFormat("HH:mm", Locale.US);
        SimpleDateFormat day = new SimpleDateFormat("EEEE d MMMM", Locale.US);
        time.setTimeZone(zone);
        day.setTimeZone(zone);
        Date now = new Date();
        clock.setText(time.format(now));
        date.setText(day.format(now));
    }

    // ---- The view through the window --------------------------------------------------------------------

    private long slotMillis() {
        return Config.VIEW_MINUTES * 60_000L;
    }

    private int viewIndex() {
        return (int) ((System.currentTimeMillis() / slotMillis() + skipped) % Body.ALL.length);
    }

    private Body nextBody() {
        return Body.ALL[(viewIndex() + 1) % Body.ALL.length];
    }

    private long minutesToNext() {
        long left = slotMillis() - System.currentTimeMillis() % slotMillis();
        return Math.max(1, (left + 59_999) / 60_000);
    }

    /** Shows the body this ten-minute slot belongs to, and comes back when the slot ends. */
    private void syncView() {
        Body now = Body.ALL[viewIndex()];
        planet.show(now);
        inView.setText("IN VIEW  ·  " + now.name.toUpperCase(Locale.US));
        if (nextDisc != null) nextDisc.setImageResource(nextBody().disc);
        if (nextTile != null && nextTile.isFocused()) tileLabel.setText(nextLabel());
        handler.removeCallbacks(syncView);
        handler.postDelayed(syncView, slotMillis() - System.currentTimeMillis() % slotMillis() + 250);
    }

    private String nextLabel() {
        return "Next: " + nextBody().name + " in " + minutesToNext() + " min";
    }

    // ---- Weather ----------------------------------------------------------------------------------------

    private void refreshWeather() {
        handler.removeCallbacks(refreshWeather);
        long every = Config.WEATHER_REFRESH_MINUTES * 60_000L;
        handler.postDelayed(refreshWeather, every);
        if (fetching || System.currentTimeMillis() - weatherAt < every) return;
        fetching = true;
        new Thread(() -> {
            try {
                Weather w = Weather.fetch();
                runOnUiThread(() -> {
                    weatherAt = System.currentTimeMillis();
                    prefs.edit().putString("weather", w.temperature + "," + w.code + "," + (w.day ? 1 : 0)).apply();
                    showWeather(w);
                });
            } catch (Exception e) {
                Log.w(TAG, "weather fetch failed", e);
            } finally {
                fetching = false;
            }
        }, "weather").start();
    }

    private void showWeather(Weather w) {
        weatherIcon.set(w);
        String words = w.describe();
        weatherText.setText(w.temperature + "°" + (words.isEmpty() ? "" : " · " + words));
    }

    // ---- Dock -------------------------------------------------------------------------------------------

    private void buildDock() {
        View focused = dock.getFocusedChild();
        int keep = focused == null ? 0 : dock.indexOfChild(focused);
        dock.removeAllViews();
        PackageManager pm = getPackageManager();
        for (String pkg : Config.DOCK_APPS) {
            Intent launch = pm.getLeanbackLaunchIntentForPackage(pkg);
            if (launch == null) launch = pm.getLaunchIntentForPackage(pkg);
            if (launch == null) continue;
            try {
                Drawable icon = pm.getApplicationInfo(pkg, 0).icon != 0 ? pm.getApplicationIcon(pkg) : pm.getApplicationBanner(pkg);
                String label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
                Intent start = launch;
                addTile(image(icon, 6, ImageView.ScaleType.FIT_CENTER), 0xFF15171C, () -> label, () -> startActivity(start));
            } catch (PackageManager.NameNotFoundException e) {
                Log.w(TAG, pkg + " vanished", e);
            }
        }

        FrameLayout next = new FrameLayout(this);
        nextDisc = image(getDrawable(nextBody().disc), 0, ImageView.ScaleType.FIT_CENTER);
        next.addView(nextDisc, at(Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, 7, 0, 0, 58, 58));
        TextView caption = text(12, HUD_BLUE, mono, 0.2f);
        caption.setShadowLayer(0, 0, 0, 0);
        caption.setText("NEXT");
        next.addView(caption, at(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 0, 0, 5));
        nextTile = addTile(next, 0xFF070A12, this::nextLabel, () -> {
            skipped++;
            syncView();
        });

        ImageView gear = image(getDrawable(R.drawable.ic_settings), 22, ImageView.ScaleType.FIT_CENTER);
        addTile(gear, 0xFF6F7074, () -> "Settings", () -> startActivity(new Intent(Settings.ACTION_SETTINGS)));

        TextView dots = text(30, 0xFFFFFFFF, mono, 0f);
        dots.setShadowLayer(0, 0, 0, 0);
        dots.setGravity(Gravity.CENTER);
        dots.setText("•••");
        addTile(dots, 0xFF7E7F83, () -> "All apps", this::openOverlay);

        if (overlay.getVisibility() != View.VISIBLE) dock.getChildAt(Math.min(keep, dock.getChildCount() - 1)).requestFocus();
    }

    private interface Label {
        String get();
    }

    private View addTile(View content, int color, Label label, Runnable click) {
        FrameLayout tile = new FrameLayout(this);
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(px(20));
        tile.setBackground(background);
        tile.setClipToOutline(true);
        tile.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), px(20));
            }
        });
        tile.setElevation(px(8));
        tile.addView(content, match());
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(px(20));
        ring.setStroke(px(3), 0xFFFFFFFF);
        ring.setAlpha(0);
        tile.setForeground(ring);
        tile.setFocusable(true);
        tile.setOnClickListener(v -> {
            try {
                click.run();
            } catch (RuntimeException e) {
                Log.w(TAG, "could not open", e);
            }
            if (v.isFocused()) tileLabel.setText(label.get());
        });
        tile.setOnFocusChangeListener((v, has) -> {
            v.animate().scaleX(has ? 1.2f : 1f).scaleY(has ? 1.2f : 1f).translationY(has ? -px(6) : 0).setDuration(140).start();
            ring.setAlpha(has ? 255 : 0);
            if (!has) return;
            tileLabel.setText(label.get());
            v.post(() -> {
                tileLabel.measure(0, 0);
                tileLabel.setTranslationX(dock.getLeft() + v.getLeft() + v.getWidth() / 2f - tileLabel.getMeasuredWidth() / 2f);
            });
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(TILE), px(TILE));
        lp.setMargins(px(TILE_GAP / 2), 0, px(TILE_GAP / 2), 0);
        dock.addView(tile, lp);
        return tile;
    }

    // ---- All apps ---------------------------------------------------------------------------------------

    private View buildOverlay() {
        FrameLayout panel = new FrameLayout(this);
        panel.setBackgroundColor(0xF2080A10);
        panel.setVisibility(View.GONE);
        TextView title = text(19, HUD_BLUE, mono, 0.18f);
        title.setText("ALL APPS");
        panel.addView(title, at(Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, 70, 0, 0));
        grid = new GridView(this);
        grid.setNumColumns(5);
        grid.setVerticalSpacing(px(34));
        grid.setHorizontalSpacing(px(28));
        grid.setClipToPadding(false);
        grid.setPadding(px(20), px(20), px(20), px(60));
        grid.setVerticalScrollBarEnabled(false);
        GradientDrawable selector = new GradientDrawable();
        selector.setCornerRadius(px(16));
        selector.setStroke(px(3), 0xFFFFFFFF);
        grid.setSelector(selector);
        grid.setDrawSelectorOnTop(true);
        panel.addView(grid, at(Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, 130, 0, 0, 1640, 950));
        return panel;
    }

    private void openOverlay() {
        PackageManager pm = getPackageManager();
        Intent query = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        List<ResolveInfo> apps = new ArrayList<>(pm.queryIntentActivities(query, 0));
        apps.removeIf(a -> a.activityInfo.packageName.equals(getPackageName()));
        apps.sort((a, b) -> a.loadLabel(pm).toString().compareToIgnoreCase(b.loadLabel(pm).toString()));
        grid.setAdapter(new BaseAdapter() {
            @Override
            public int getCount() {
                return apps.size();
            }

            @Override
            public Object getItem(int position) {
                return apps.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View reuse, ViewGroup parent) {
                ResolveInfo app = apps.get(position);
                LinearLayout cell = new LinearLayout(MainActivity.this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(px(8), px(8), px(8), px(8));
                Drawable banner = app.activityInfo.loadBanner(pm);
                ImageView art = image(banner != null ? banner : app.loadIcon(pm), banner != null ? 0 : 24,
                        banner != null ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.FIT_CENTER);
                GradientDrawable back = new GradientDrawable();
                back.setColor(0xFF15171C);
                back.setCornerRadius(px(12));
                art.setBackground(back);
                art.setClipToOutline(true);
                cell.addView(art, new LinearLayout.LayoutParams(px(288), px(162)));
                TextView name = text(19, WHITE, mono, 0f);
                name.setText(app.loadLabel(pm));
                name.setSingleLine(true);
                name.setPadding(0, px(10), 0, 0);
                cell.addView(name, wrap());
                return cell;
            }
        });
        grid.setOnItemClickListener((parent, view, position, id) -> {
            ResolveInfo app = apps.get(position);
            Intent start = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
                    .setClassName(app.activityInfo.packageName, app.activityInfo.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            try {
                startActivity(start);
            } catch (RuntimeException e) {
                Log.w(TAG, "could not open " + app.activityInfo.packageName, e);
            }
        });
        overlay.setVisibility(View.VISIBLE);
        dock.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        grid.requestFocus();
        grid.setSelection(0);
    }

    private void closeOverlay() {
        if (overlay.getVisibility() != View.VISIBLE) return;
        overlay.setVisibility(View.GONE);
        dock.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        dock.getChildAt(dock.getChildCount() - 1).requestFocus();
    }

    // ---- Small helpers ----------------------------------------------------------------------------------

    private int px(float designPixels) {
        return Math.round(designPixels * unit);
    }

    private TextView text(float size, int color, Typeface face, float spacing) {
        TextView view = new TextView(this);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * unit);
        view.setTextColor(color);
        view.setTypeface(face);
        view.setLetterSpacing(spacing);
        view.setIncludeFontPadding(false);
        view.setShadowLayer(px(10), 0, px(1), SHADOW);
        return view;
    }

    private ImageView image(Drawable drawable, int padding, ImageView.ScaleType type) {
        ImageView view = new ImageView(this);
        view.setImageDrawable(drawable);
        view.setScaleType(type);
        view.setPadding(px(padding), px(padding), px(padding), px(padding));
        return view;
    }

    private static FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private FrameLayout.LayoutParams at(int gravity, int left, int top, int right, int bottom) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, gravity);
        lp.setMargins(px(left), px(top), px(right), px(bottom));
        return lp;
    }

    private FrameLayout.LayoutParams at(int gravity, int left, int top, int right, int bottom, int width, int height) {
        FrameLayout.LayoutParams lp = at(gravity, left, top, right, bottom);
        lp.width = px(width);
        lp.height = px(height);
        return lp;
    }

    /** The four corner marks around the clock block. */
    private final class Brackets extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Brackets(Context context) {
            super(context);
            paint.setColor(0xAA8CC4EA);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1, px(2)));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float l = px(540), r = px(1380), t = px(176), b = px(574), arm = px(30);
            for (int i = 0; i < 4; i++) {
                float x = i % 2 == 0 ? l : r, y = i < 2 ? t : b;
                canvas.drawLine(x, y, x + (i % 2 == 0 ? arm : -arm), y, paint);
                canvas.drawLine(x, y, x, y + (i < 2 ? arm : -arm), paint);
            }
        }
    }
}
