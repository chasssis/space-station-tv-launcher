package home.station;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** A small line icon for the current conditions, drawn in the text colour. */
final class WeatherIcon extends View {
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private Weather weather;

    WeatherIcon(Context context) {
        super(context);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setColor(0xFFFFFFFF);
    }

    void set(Weather w) {
        weather = w;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (weather == null) return;
        float s = getWidth(), u = s / 24f;
        line.setStrokeWidth(u * 1.6f);
        int code = weather.code;
        if (code <= 1) {
            if (weather.day) sun(c, s / 2, s / 2, u * 4.2f, u);
            else moon(c, u);
            return;
        }
        if (code == 2) {
            if (weather.day) sun(c, u * 8, u * 8, u * 3f, u * 0.8f);
            cloud(c, u, u * 4, u * 3);
            return;
        }
        if (code == 45 || code == 48) {
            for (int i = 0; i < 4; i++) c.drawLine(u * (i % 2 == 0 ? 4 : 6), u * (6 + i * 4), u * (i % 2 == 0 ? 20 : 18), u * (6 + i * 4), line);
            return;
        }
        cloud(c, u, u * 2, code == 3 ? u * 2 : 0);
        if (code == 3) return;
        boolean snow = code >= 71 && code <= 77 || code == 85 || code == 86;
        if (code >= 95) {
            path.rewind();
            path.moveTo(u * 13, u * 14);
            path.lineTo(u * 10, u * 18.5f);
            path.lineTo(u * 13.5f, u * 18.5f);
            path.lineTo(u * 11, u * 23);
            c.drawPath(path, line);
            return;
        }
        for (int i = 0; i < 3; i++) {
            float x = u * (8 + i * 4);
            if (snow) c.drawPoint(x, u * 20, line);
            else c.drawLine(x, u * 18, x - u * 1.2f, u * 21.5f, line);
        }
    }

    private void sun(Canvas c, float cx, float cy, float r, float u) {
        c.drawCircle(cx, cy, r, line);
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            float x = (float) Math.cos(a), y = (float) Math.sin(a);
            c.drawLine(cx + x * (r + u * 2.2f), cy + y * (r + u * 2.2f), cx + x * (r + u * 4.2f), cy + y * (r + u * 4.2f), line);
        }
    }

    private void moon(Canvas c, float u) {
        path.rewind();
        path.addArc(new RectF(u * 5, u * 4, u * 21, u * 20), 40, 280);
        path.arcTo(new RectF(u * 11, u * 2, u * 23, u * 14), 130, -175);
        c.drawPath(path, line);
    }

    private void cloud(Canvas c, float u, float dx, float dy) {
        path.rewind();
        path.moveTo(dx + u * 5, dy + u * 15);
        path.arcTo(new RectF(dx + u * 1.5f, dy + u * 8, dx + u * 8.5f, dy + u * 15), 90, 180);
        path.arcTo(new RectF(dx + u * 5, dy + u * 3, dx + u * 14, dy + u * 12), 190, 150);
        path.arcTo(new RectF(dx + u * 11, dy + u * 7, dx + u * 19, dy + u * 15), 270, 180);
        path.close();
        c.drawPath(path, line);
    }
}
