package com.hexp.campuscarpool.ui;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

final class CampusBackdrop extends Drawable {
    private static final int CANVAS_WIDTH = 400;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final int pale;
    private final int ink;
    private final boolean cover;
    private final float corner;
    private final long startedAt = SystemClock.uptimeMillis();
    private final Runnable frame = this::invalidateSelf;
    private LinearGradient sky;
    private int alpha = 255;

    CampusBackdrop(int pale, int ink, boolean cover) {
        this.pale = pale;
        this.ink = ink;
        this.cover = cover;
        this.corner = 0.055f;
    }

    @Override protected void onBoundsChange(Rect bounds) {
        if (bounds.isEmpty()) return;
        float height = bounds.height() * (float) CANVAS_WIDTH / bounds.width();
        sky = cover
                ? new LinearGradient(0, 0, CANVAS_WIDTH, height * 0.6f,
                        mix(ink, 0xff101c2b, 0.40f), ink, Shader.TileMode.CLAMP)
                : new LinearGradient(0, 0, CANVAS_WIDTH, height,
                        mix(pale, Color.WHITE, 0.60f), mix(pale, ink, 0.12f), Shader.TileMode.CLAMP);
    }

    @Override public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.isEmpty()) return;
        boolean moving = ValueAnimator.areAnimatorsEnabled();
        float seconds = moving ? (SystemClock.uptimeMillis() - startedAt) / 1000f : 0;
        float scale = bounds.width() / (float) CANVAS_WIDTH;
        float height = bounds.height() / scale;

        int saved = canvas.save();
        if (alpha < 255) canvas.saveLayerAlpha(bounds.left, bounds.top, bounds.right, bounds.bottom, alpha);
        canvas.translate(bounds.left, bounds.top);
        canvas.scale(scale, scale);
        if (cover) {
            path.reset();
            float radius = CANVAS_WIDTH * corner;
            path.addRoundRect(0, 0, CANVAS_WIDTH, height, radius, radius, Path.Direction.CW);
            canvas.clipPath(path);
        }
        paint.setColor(Color.WHITE);
        paint.setShader(sky);
        canvas.drawRect(0, 0, CANVAS_WIDTH, height, paint);
        paint.setShader(null);

        float horizon = cover ? height - 23 : height - 82;
        drawCloud(canvas, (cover ? 204 : 308) + drift(seconds, 15), cover ? 32 : 70, cover ? 0.85f : 1.05f);
        drawCloud(canvas, (cover ? 324 : 38) + drift(seconds + 5, 22), cover ? 17 : 141, 0.6f);
        drawCampus(canvas, horizon);
        drawLeaves(canvas, seconds, cover ? 0 : height - 270);
        canvas.restoreToCount(saved);
        unscheduleSelf(frame);
        if (moving && isVisible()) scheduleSelf(frame, SystemClock.uptimeMillis() + 50);
    }

    private void drawCampus(Canvas canvas, float horizon) {
        int distant = cover ? mix(ink, pale, 0.24f) : mix(pale, ink, 0.15f);
        int wall = cover ? mix(ink, pale, 0.35f) : mix(pale, ink, 0.26f);
        int lit = cover ? mix(0xffefb778, pale, 0.28f) : mix(pale, Color.WHITE, 0.70f);
        int garden = cover ? mix(ink, 0xff0d2827, 0.38f) : mix(pale, ink, 0.21f);
        int grass = cover ? mix(ink, pale, 0.13f) : mix(pale, ink, 0.12f);

        paint.setColor(distant);
        canvas.drawOval(-45, horizon - 21, 275, horizon + 42, paint);
        canvas.drawOval(185, horizon - 42, 494, horizon + 50, paint);
        if (!cover) {
            drawBuilding(canvas, 25, horizon, 73, 37, distant, lit);
        }
        drawBuilding(canvas, cover ? 232 : 214, horizon, 128, cover ? 55 : 53, wall, lit);
        drawBuilding(canvas, cover ? 331 : 324, horizon, 56, 34, distant, lit);

        paint.setColor(grass);
        canvas.drawRect(0, horizon, CANVAS_WIDTH, horizon + 110, paint);
        paint.setColor(cover ? mix(ink, pale, 0.24f) : mix(pale, Color.WHITE, 0.55f));
        path.reset();
        path.moveTo(273, horizon);
        path.cubicTo(252, horizon + 17, 242, horizon + 35, 182, horizon + 110);
        path.lineTo(338, horizon + 110);
        path.cubicTo(302, horizon + 63, 285, horizon + 39, 305, horizon);
        path.close();
        canvas.drawPath(path, paint);

        drawTree(canvas, cover ? 209 : 17, horizon + 9, cover ? 0.75f : 0.95f, garden, wall);
        drawTree(canvas, 379, horizon + 10, 1.22f, garden, wall);
        if (!cover) drawTree(canvas, 58, horizon + 19, 0.65f, garden, wall);
    }

    private void drawBuilding(Canvas canvas, float left, float base, float width, float height,
                              int wall, int windows) {
        paint.setColor(wall);
        canvas.drawRect(left, base - height, left + width, base, paint);
        path.reset();
        path.moveTo(left - 5, base - height);
        path.lineTo(left + width * 0.32f, base - height - 11);
        path.lineTo(left + width + 4, base - height);
        path.close();
        canvas.drawPath(path, paint);
        paint.setColor(windows);
        for (float x = left + 9; x + 8 < left + width; x += 16) {
            canvas.drawRoundRect(x, base - height + 10, x + 6, base - height + 18, 1, 1, paint);
            canvas.drawRoundRect(x, base - 15, x + 6, base - 7, 1, 1, paint);
        }
    }

    private void drawTree(Canvas canvas, float x, float y, float size, int shade, int light) {
        paint.setColor(shade);
        canvas.drawRoundRect(x - 2 * size, y - 31 * size, x + 2 * size, y, 1, 1, paint);
        canvas.drawOval(x - 17 * size, y - 48 * size, x + 13 * size, y - 20 * size, paint);
        paint.setColor(light);
        canvas.drawOval(x - 7 * size, y - 58 * size, x + 19 * size, y - 27 * size, paint);
    }

    private void drawCloud(Canvas canvas, float x, float y, float scale) {
        paint.setColor(cover ? mix(ink, pale, 0.29f) : 0xddeffff7);
        canvas.drawRoundRect(x - 23 * scale, y, x + 33 * scale, y + 8 * scale, 5, 5, paint);
        canvas.drawOval(x - 6 * scale, y - 7 * scale, x + 17 * scale, y + 7 * scale, paint);
        canvas.drawOval(x + 12 * scale, y - 3 * scale, x + 27 * scale, y + 8 * scale, paint);
    }

    private void drawLeaves(Canvas canvas, float seconds, float start) {
        for (int i = 0; i < (cover ? 4 : 7); i++) {
            float progress = (seconds * (3.0f + i * 0.2f) + i * 31) % (cover ? 78 : 174);
            float x = (cover ? 244 + i * 36 : (i % 2 == 0 ? 19 + i * 7 : 324 + i * 6))
                    + drift(seconds + i * 2, 10);
            float y = start + 18 + progress;
            int saved = canvas.save();
            canvas.rotate(25 + drift(seconds + i, 31), x, y);
            paint.setColor(cover ? mix(ink, 0xffe7bc6e, 0.6f) : mix(pale, 0xffa88843, 0.28f));
            canvas.drawOval(x - 4, y - 2, x + 4, y + 2, paint);
            canvas.restoreToCount(saved);
        }
    }

    private static float drift(float seconds, float distance) {
        return (float) Math.sin(seconds * 0.2f) * distance;
    }

    private static int mix(int left, int right, float ratio) {
        return Color.rgb((int) (Color.red(left) * (1 - ratio) + Color.red(right) * ratio),
                (int) (Color.green(left) * (1 - ratio) + Color.green(right) * ratio),
                (int) (Color.blue(left) * (1 - ratio) + Color.blue(right) * ratio));
    }

    @Override public void getOutline(Outline outline) {
        if (cover) outline.setRoundRect(getBounds(), getBounds().width() * corner);
        else outline.setRect(getBounds());
    }

    @Override public boolean setVisible(boolean visible, boolean restart) {
        if (!visible) unscheduleSelf(frame);
        return super.setVisible(visible, restart);
    }

    @Override public void setAlpha(int alpha) {
        this.alpha = alpha;
        invalidateSelf();
    }

    @Override public void setColorFilter(ColorFilter filter) {
        paint.setColorFilter(filter);
        invalidateSelf();
    }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
