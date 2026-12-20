package com.hexp.campuscarpool.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import com.hexp.campuscarpool.domain.CampusMap;
import com.hexp.campuscarpool.domain.CampusMap.GeoPoint;
import com.hexp.campuscarpool.domain.CampusMap.MapLeg;
import com.hexp.campuscarpool.domain.CampusMap.MapPin;
import com.hexp.campuscarpool.domain.CampusMap.PixelBounds;
import com.hexp.campuscarpool.domain.CampusMap.ScreenPoint;
import com.hexp.campuscarpool.domain.Catalog;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java interactive offline Beijing street map backed by bundled high-res tiles
 * (assets/beijing_offline_map.jpg) + exact Web Mercator / GCJ-02 projection.
 * Supports pinch-to-zoom, pan, double-tap reset, multi-leg route overlays,
 * live shared GPS pin rendering, and landmark tap selection.
 */
public final class CampusMapView extends View {
    public interface OnPlaceSelectedListener {
        void onPlaceSelected(MapPin pin);
    }

    public interface OnCoordinatePickedListener {
        void onCoordinatePicked(GeoPoint point, String hintLabel);
    }

    private static Bitmap cachedBasemap;

    private static final int COLOR_FALLBACK_BG = 0xfff2f5fa;
    private static final int COLOR_TAXI = 0xffd95b26;
    private static final int COLOR_TRANSIT = 0xff0b57d0;
    private static final int COLOR_ORIGIN = 0xff16794c;
    private static final int COLOR_DEST = 0xffd95b26;
    private static final int COLOR_CUSTOM_PIN = 0xffb3261e;
    private static final int COLOR_PIN_DEFAULT = 0xff1c4d8f;
    private static final int COLOR_NAVY = 0xff152440;
    private static final int COLOR_LABEL_BG = 0xf2ffffff;

    private final float dp;
    private final Bitmap basemap;
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dashedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix mapMatrix = new Matrix();
    private final Path sharedPath = new Path();
    private final RectF sharedRect = new RectF();
    private final Map<String, ScreenPoint> projectedPins = new HashMap<>();

    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector gestureDetector;

    private String originId;
    private String destinationId;
    private List<MapLeg> legs = Collections.emptyList();
    private GeoPoint customPin;
    private String customPinLabel;
    private PixelBounds focusBounds = CampusMap.defaultPixelBounds();
    private String summaryBadge = "";
    private boolean interactive = true;
    private boolean compactHud = false;
    private boolean pinOnly = false;
    private OnPlaceSelectedListener placeListener;
    private OnCoordinatePickedListener coordinatePickerListener;

    private float zoom = 1.0f;
    private float panX = 0f;
    private float panY = 0f;

    public CampusMapView(Context context) {
        super(context);
        dp = context.getResources().getDisplayMetrics().density;
        basemap = loadBasemap(context.getApplicationContext());

        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);

        dashedPaint.setStyle(Paint.Style.STROKE);
        dashedPaint.setStrokeCap(Paint.Cap.ROUND);
        dashedPaint.setStrokeJoin(Paint.Join.ROUND);
        dashedPaint.setPathEffect(new DashPathEffect(new float[]{9 * dp, 5.5f * dp}, 0));

        textPaint.setTextSize(11 * dp);
        textPaint.setColor(COLOR_NAVY);
        badgePaint.setStyle(Paint.Style.FILL);

        setContentDescription("北京离线出行地图，可拖动、双指缩放或点击地标选择起终点");
        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector detector) {
                float previous = zoom;
                zoom = clamp(zoom * detector.getScaleFactor(), 0.85f, 4.0f);
                float ratio = zoom / previous;
                float fx = detector.getFocusX() - getWidth() * 0.5f;
                float fy = detector.getFocusY() - getHeight() * 0.5f;
                panX = (panX - fx) * ratio + fx;
                panY = (panY - fy) * ratio + fy;
                clampPan();
                invalidate();
                return true;
            }
        });
        gestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                if (!interactive) return false;
                panX -= dx;
                panY -= dy;
                clampPan();
                invalidate();
                return true;
            }

            @Override public boolean onDoubleTap(MotionEvent e) {
                if (!interactive) return false;
                if (zoom > 1.25f) resetView();
                else {
                    zoom = 2.1f;
                    clampPan();
                    invalidate();
                }
                return true;
            }

            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                if (coordinatePickerListener != null) {
                    MapPin hit = CampusMap.findNearestPin(e.getX(), e.getY(), projectedPins, 24 * dp);
                    if (hit != null) {
                        updatePickedPin(hit.point(), hit.name());
                        coordinatePickerListener.onCoordinatePicked(hit.point(), hit.name());
                    } else {
                        GeoPoint tapped = viewToGeo(e.getX(), e.getY());
                        if (tapped != null) {
                            String near = nearestPlaceHint(tapped);
                            updatePickedPin(tapped, near);
                            coordinatePickerListener.onCoordinatePicked(tapped, near);
                        }
                    }
                    return true;
                }
                if (placeListener == null) return false;
                MapPin hit = CampusMap.findNearestPin(e.getX(), e.getY(), projectedPins, 26 * dp);
                if (hit != null) {
                    placeListener.onPlaceSelected(hit);
                    return true;
                }
                return false;
            }
        });
    }

    private static Bitmap loadBasemap(Context context) {
        if (cachedBasemap != null && !cachedBasemap.isRecycled()) return cachedBasemap;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inPreferredConfig = Bitmap.Config.RGB_565;
        try (InputStream stream = context.getAssets().open(CampusMap.OFFLINE_MAP_ASSET)) {
            cachedBasemap = BitmapFactory.decodeStream(stream, null, opts);
        } catch (IOException ignored) {
            return null;
        }
        return cachedBasemap;
    }

    public void setInteractive(boolean enabled) {
        this.interactive = enabled;
    }

    public void setOnPlaceSelectedListener(OnPlaceSelectedListener listener) {
        this.placeListener = listener;
    }

    public void setOnCoordinatePickedListener(OnCoordinatePickedListener listener) {
        this.coordinatePickerListener = listener;
    }

    public void setCompactHud(boolean compact) {
        this.compactHud = compact;
        invalidate();
    }

    public void setPinOnly(boolean only) {
        this.pinOnly = only;
        invalidate();
    }

    public void showAllPlaces(String originId, String destinationId) {
        setState(originId, destinationId, Collections.emptyList(), null, null, false, false);
    }

    public void showRoute(String originId, String destinationId, List<MapLeg> routeLegs, boolean fitFocus) {
        setState(originId, destinationId, routeLegs, null, null, fitFocus, false);
    }

    public void showLocation(String originId, String destinationId, List<MapLeg> routeLegs,
                             GeoPoint pin, String pinLabel) {
        setState(originId, destinationId, routeLegs, pin, pinLabel, true, false);
    }

    /** Tight neighborhood view centered on a shared pin — ideal for chat message bubbles. */
    public void showSharedPinCard(String originId, String destinationId, List<MapLeg> routeLegs,
                                  GeoPoint pin, String pinLabel) {
        setState(originId, destinationId, routeLegs, pin, pinLabel, true, true);
    }

    /** Moves the picked pin cleanly without resetting current zoom/pan. */
    public void updatePickedPin(GeoPoint pin, String pinLabel) {
        this.customPin = pin;
        this.customPinLabel = pinLabel;
        GeoPoint originPt = CampusMap.coordinateOf(originId);
        if (pin != null && originPt != null) {
            summaryBadge = "距出发地" + CampusMap.formatDistance(pin, originPt);
        } else if (pin != null) {
            summaryBadge = "已选地图位置";
        }
        invalidate();
    }

    private void setState(String originId, String destinationId, List<MapLeg> routeLegs,
                          GeoPoint pin, String pinLabel, boolean fitFocus, boolean closeUpPin) {
        this.originId = originId;
        this.destinationId = destinationId;
        this.legs = routeLegs == null ? Collections.emptyList() : routeLegs;
        this.customPin = pin;
        this.customPinLabel = pinLabel;

        List<GeoPoint> focus = new ArrayList<>();
        GeoPoint originPt = CampusMap.coordinateOf(originId);
        GeoPoint destPt = CampusMap.coordinateOf(destinationId);
        if (originPt != null) focus.add(originPt);
        if (destPt != null) focus.add(destPt);
        for (MapLeg leg : this.legs) focus.addAll(leg.points());
        if (pin != null && CampusMap.isInsideOfflineMap(pin)) focus.add(pin);

        if (closeUpPin && pin != null && CampusMap.isInsideOfflineMap(pin)) {
            this.focusBounds = CampusMap.neighborhoodBounds(pin, 240f);
        } else if (fitFocus && focus.size() >= 2) {
            this.focusBounds = CampusMap.pixelBoundsFor(focus, 0.24f);
        } else if (fitFocus && focus.size() == 1) {
            this.focusBounds = CampusMap.pixelBoundsFor(
                    Arrays.asList(focus.get(0), CampusMap.coordinateOf(Catalog.CAMPUS_ID)), 0.24f);
        } else {
            this.focusBounds = CampusMap.defaultPixelBounds();
        }

        if (pin != null && !CampusMap.isInsideOfflineMap(pin)) {
            summaryBadge = "坐标位于北京地图外";
        } else if (pin != null && originPt != null) {
            summaryBadge = "距出发地" + CampusMap.formatDistance(pin, originPt);
        } else if (originPt != null && destPt != null && !originId.equals(destinationId)) {
            summaryBadge = CampusMap.formatDistance(originPt, destPt);
        } else {
            summaryBadge = "北京离线地图 · 10 处地标";
        }
        resetView();
    }

    private GeoPoint viewToGeo(float vx, float vy) {
        float scale = effectiveScale();
        if (scale <= 0f) return null;
        float bx = focusBounds.centerX() + (vx - getWidth() * 0.5f - panX) / scale;
        float by = focusBounds.centerY() + (vy - getHeight() * 0.5f - panY) / scale;
        bx = clamp(bx, 0f, CampusMap.BITMAP_WIDTH);
        by = clamp(by, 0f, CampusMap.BITMAP_HEIGHT);
        return CampusMap.fromMapPixel(bx, by);
    }

    private static String nearestPlaceHint(GeoPoint point) {
        MapPin nearest = null;
        double minKm = Double.POSITIVE_INFINITY;
        for (MapPin pin : CampusMap.allPins()) {
            double km = CampusMap.distanceKm(point, pin.point());
            if (km < minKm) {
                minKm = km;
                nearest = pin;
            }
        }
        if (nearest != null && minKm <= 2.5) return nearest.name() + "附近";
        return "地图集合点";
    }

    public void zoomIn() {
        zoom = clamp(zoom * 1.38f, 0.85f, 4.0f);
        clampPan();
        invalidate();
    }

    public void zoomOut() {
        zoom = clamp(zoom / 1.38f, 0.85f, 4.0f);
        clampPan();
        invalidate();
    }

    public void resetView() {
        zoom = 1.0f;
        panX = 0f;
        panY = 0f;
        invalidate();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!interactive && placeListener == null && coordinatePickerListener == null) return super.onTouchEvent(event);
        if (interactive && getParent() != null) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
                getParent().requestDisallowInterceptTouchEvent(true);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                getParent().requestDisallowInterceptTouchEvent(false);
            }
        }
        boolean handled = false;
        if (interactive) handled = scaleDetector.onTouchEvent(event);
        handled = gestureDetector.onTouchEvent(event) || handled;
        return handled || super.onTouchEvent(event);
    }

    private float baseScale() {
        float pad = 16 * dp;
        float availW = Math.max(1f, getWidth() - pad * 2f);
        float availH = Math.max(1f, getHeight() - pad * 2f);
        return Math.min(availW / focusBounds.width(), availH / focusBounds.height());
    }

    private float minCoverScale() {
        if (getWidth() <= 0 || getHeight() <= 0) return 0.1f;
        return Math.max(getWidth() / CampusMap.BITMAP_WIDTH, getHeight() / CampusMap.BITMAP_HEIGHT);
    }

    private float effectiveScale() {
        return Math.max(baseScale() * zoom, minCoverScale());
    }

    private void clampPan() {
        if (getWidth() <= 0 || getHeight() <= 0) return;
        float s = effectiveScale();
        float halfW = getWidth() * 0.5f;
        float halfH = getHeight() * 0.5f;
        float maxPanX = focusBounds.centerX() * s - halfW;
        float minPanX = halfW - (CampusMap.BITMAP_WIDTH - focusBounds.centerX()) * s;
        float maxPanY = focusBounds.centerY() * s - halfH;
        float minPanY = halfH - (CampusMap.BITMAP_HEIGHT - focusBounds.centerY()) * s;
        panX = minPanX <= maxPanX ? clamp(panX, minPanX, maxPanX) : (minPanX + maxPanX) * 0.5f;
        panY = minPanY <= maxPanY ? clamp(panY, minPanY, maxPanY) : (minPanY + maxPanY) * 0.5f;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private ScreenPoint toView(GeoPoint point) {
        ScreenPoint px = CampusMap.toMapPixel(point);
        float scale = effectiveScale();
        float vx = getWidth() * 0.5f + (px.x() - focusBounds.centerX()) * scale + panX;
        float vy = getHeight() * 0.5f + (px.y() - focusBounds.centerY()) * scale + panY;
        return new ScreenPoint(vx, vy);
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        clampPan();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        clampPan();

        sharedRect.set(0, 0, w, h);
        fillPaint.setColor(COLOR_FALLBACK_BG);
        canvas.drawRoundRect(sharedRect, 16 * dp, 16 * dp, fillPaint);

        canvas.save();
        sharedPath.reset();
        sharedPath.addRoundRect(sharedRect, 16 * dp, 16 * dp, Path.Direction.CW);
        canvas.clipPath(sharedPath);

        drawBasemap(canvas, w, h);
        drawRouteLegs(canvas);
        if (!pinOnly) drawPins(canvas);
        drawCustomPin(canvas);
        drawHud(canvas, w, h);

        canvas.restore();

        strokePaint.setColor(Ui.OUTLINE);
        strokePaint.setStrokeWidth(1.0f * dp);
        sharedRect.set(0.5f * dp, 0.5f * dp, w - 0.5f * dp, h - 0.5f * dp);
        canvas.drawRoundRect(sharedRect, 16 * dp, 16 * dp, strokePaint);
    }

    private void drawBasemap(Canvas canvas, int w, int h) {
        if (basemap == null) return;
        float scale = effectiveScale();
        float sx = CampusMap.BITMAP_WIDTH / (float) basemap.getWidth();
        float sy = CampusMap.BITMAP_HEIGHT / (float) basemap.getHeight();
        mapMatrix.reset();
        mapMatrix.postScale(sx, sy);
        mapMatrix.postTranslate(-focusBounds.centerX(), -focusBounds.centerY());
        mapMatrix.postScale(scale, scale);
        mapMatrix.postTranslate(w * 0.5f + panX, h * 0.5f + panY);
        canvas.drawBitmap(basemap, mapMatrix, bitmapPaint);
        fillPaint.setColor(0x14ffffff);
        canvas.drawRect(0, 0, w, h, fillPaint);
    }

    private void drawRouteLegs(Canvas canvas) {
        for (MapLeg leg : legs) {
            if (leg.points().size() < 2) continue;
            // Crisp white outline under route stroke so it stands out sharply over real roads
            strokePaint.setColor(0xd8ffffff);
            strokePaint.setStrokeWidth(8.5f * dp);
            drawPolyline(canvas, leg.points(), strokePaint);

            if (leg.carpoolTaxi()) {
                strokePaint.setColor(COLOR_TAXI);
                strokePaint.setStrokeWidth(4.6f * dp);
                drawPolyline(canvas, leg.points(), strokePaint);
            } else {
                dashedPaint.setColor(COLOR_TRANSIT);
                dashedPaint.setStrokeWidth(4.2f * dp);
                drawPolyline(canvas, leg.points(), dashedPaint);
            }

            List<GeoPoint> pts = leg.points();
            int midIdx = pts.size() / 2;
            ScreenPoint a = toView(pts.get(midIdx - 1));
            ScreenPoint b = toView(pts.get(midIdx));
            drawArrow(canvas, (a.x() + b.x()) * 0.5f, (a.y() + b.y()) * 0.5f,
                    (float) Math.atan2(b.y() - a.y(), b.x() - a.x()),
                    leg.carpoolTaxi() ? COLOR_TAXI : COLOR_TRANSIT);
        }
    }

    private void drawPolyline(Canvas canvas, List<GeoPoint> points, Paint paint) {
        if (points.size() < 2) return;
        sharedPath.reset();
        ScreenPoint first = toView(points.get(0));
        sharedPath.moveTo(first.x(), first.y());
        for (int i = 1; i < points.size(); i++) {
            ScreenPoint next = toView(points.get(i));
            sharedPath.lineTo(next.x(), next.y());
        }
        canvas.drawPath(sharedPath, paint);
    }

    private void drawArrow(Canvas canvas, float cx, float cy, float angleRad, int color) {
        float size = 6.0f * dp;
        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate((float) Math.toDegrees(angleRad));
        fillPaint.setColor(color);
        sharedPath.reset();
        sharedPath.moveTo(size, 0);
        sharedPath.lineTo(-size * 0.8f, -size * 0.72f);
        sharedPath.lineTo(-size * 0.42f, 0);
        sharedPath.lineTo(-size * 0.8f, size * 0.72f);
        sharedPath.close();
        canvas.drawPath(sharedPath, fillPaint);
        canvas.restore();
    }

    private void drawPins(Canvas canvas) {
        projectedPins.clear();
        List<MapPin> pins = CampusMap.allPins();
        for (MapPin pin : pins) {
            projectedPins.put(pin.id(), toView(pin.point()));
        }

        List<MapPin> ordered = new ArrayList<>();
        for (MapPin pin : pins) if (!isHighlighted(pin.id())) ordered.add(pin);
        for (MapPin pin : pins) if (isHighlighted(pin.id())) ordered.add(pin);

        for (MapPin pin : ordered) {
            ScreenPoint sp = projectedPins.get(pin.id());
            boolean isOrigin = pin.id().equals(originId);
            boolean isDest = pin.id().equals(destinationId);
            boolean isHub = "liuliqiao".equals(pin.id()) && legs.size() > 1;
            int color = isOrigin ? COLOR_ORIGIN
                    : isDest ? COLOR_DEST
                    : isHub ? COLOR_TRANSIT
                    : COLOR_PIN_DEFAULT;
            float r = (isOrigin || isDest) ? 7.2f * dp : (isHub ? 5.8f * dp : 4.8f * dp);

            if (isOrigin || isDest) {
                fillPaint.setColor((color & 0x00ffffff) | 0x38000000);
                canvas.drawCircle(sp.x(), sp.y(), r + 6.0f * dp, fillPaint);
            }
            fillPaint.setColor(0xffffffff);
            canvas.drawCircle(sp.x(), sp.y(), r + 2.2f * dp, fillPaint);
            fillPaint.setColor(color);
            canvas.drawCircle(sp.x(), sp.y(), r, fillPaint);
        }

        // Priority collision-free labels: highlighted endpoints -> transfer hub -> major -> others
        List<MapPin> labelOrder = new ArrayList<>();
        for (MapPin pin : pins) if (isHighlighted(pin.id())) labelOrder.add(pin);
        for (MapPin pin : pins) if (!isHighlighted(pin.id()) && "liuliqiao".equals(pin.id()) && legs.size() > 1) labelOrder.add(pin);
        for (MapPin pin : pins) if (!labelOrder.contains(pin) && pin.major()) labelOrder.add(pin);
        for (MapPin pin : pins) if (!labelOrder.contains(pin)) labelOrder.add(pin);

        List<RectF> placed = new ArrayList<>();
        for (MapPin pin : pins) {
            if (isHighlighted(pin.id()) || ("liuliqiao".equals(pin.id()) && legs.size() > 1)) {
                ScreenPoint sp = projectedPins.get(pin.id());
                placed.add(new RectF(sp.x() - 10 * dp, sp.y() - 10 * dp, sp.x() + 10 * dp, sp.y() + 10 * dp));
            }
        }
        for (MapPin pin : labelOrder) {
            boolean isOrigin = pin.id().equals(originId);
            boolean isDest = pin.id().equals(destinationId);
            boolean isHub = "liuliqiao".equals(pin.id()) && legs.size() > 1;
            boolean required = isOrigin || isDest || isHub;
            if (!required && !pin.major() && zoom < 1.3f && !legs.isEmpty()) continue;

            ScreenPoint sp = projectedPins.get(pin.id());
            if (sp.x() < -10 * dp || sp.x() > getWidth() + 10 * dp
                    || sp.y() < -10 * dp || sp.y() > getHeight() + 10 * dp) continue;

            float r = (isOrigin || isDest) ? 7.2f * dp : (isHub ? 5.8f * dp : 4.8f * dp);
            int color = isOrigin ? COLOR_ORIGIN
                    : isDest ? COLOR_DEST
                    : isHub ? COLOR_TRANSIT
                    : COLOR_NAVY;
            String tag = isOrigin ? "起 · " + pin.name()
                    : isDest ? "终 · " + pin.name()
                    : pin.name();
            RectF chosen = drawLabelPillSmart(canvas, sp.x(), sp.y(), r, tag, color, isOrigin || isDest, placed, required);
            if (chosen != null) placed.add(chosen);
        }
    }

    private void drawCustomPin(Canvas canvas) {
        if (customPin == null || !CampusMap.isInsideOfflineMap(customPin)) return;
        ScreenPoint sp = toView(customPin);
        fillPaint.setColor(0x3cb3261e);
        canvas.drawCircle(sp.x(), sp.y(), 14 * dp, fillPaint);
        fillPaint.setColor(0xffffffff);
        canvas.drawCircle(sp.x(), sp.y(), 8.8f * dp, fillPaint);
        fillPaint.setColor(COLOR_CUSTOM_PIN);
        canvas.drawCircle(sp.x(), sp.y(), 6.4f * dp, fillPaint);
        String label = (customPinLabel == null || customPinLabel.isEmpty()) ? "共享位置" : customPinLabel;
        drawLabelPillSmart(canvas, sp.x(), sp.y(), 8.8f * dp, label, COLOR_CUSTOM_PIN, true,
                Collections.emptyList(), true);
    }

    private RectF drawLabelPillSmart(Canvas canvas, float px, float py, float r, String label,
                                     int textColor, boolean bold, List<RectF> placed, boolean required) {
        textPaint.setTextSize((bold ? 11.0f : 9.8f) * dp);
        textPaint.setFakeBoldText(bold);
        float textW = textPaint.measureText(label);
        float padX = 6.0f * dp;
        float pillW = textW + padX * 2;
        float pillH = (bold ? 19f : 16.5f) * dp;
        float minX = 6 * dp, maxX = getWidth() - pillW - 6 * dp;
        float minY = 29 * dp, maxY = getHeight() - pillH - 27 * dp;

        float[][] candidates = {
                {px - pillW * 0.5f, py - r - 6 * dp - pillH},
                {px - pillW * 0.5f, py + r + 6 * dp},
                {px + r + 6 * dp, py - pillH * 0.5f},
                {px - r - 6 * dp - pillW, py - pillH * 0.5f},
                {px - pillW - 4 * dp, py + r + 4 * dp},
                {px + 4 * dp, py - r - 6 * dp - pillH},
        };
        RectF best = null;
        for (float[] c : candidates) {
            float left = clamp(c[0], minX, maxX);
            float top = clamp(c[1], minY, maxY);
            RectF cand = new RectF(left, top, left + pillW, top + pillH);
            boolean overlaps = false;
            for (RectF other : placed) {
                if (RectF.intersects(cand, other)) {
                    overlaps = true;
                    break;
                }
            }
            if (!overlaps) {
                best = cand;
                break;
            }
        }
        if (best == null) {
            if (!required) return null;
            float left = clamp(candidates[0][0], minX, maxX);
            float top = clamp(candidates[0][1], minY, maxY);
            best = new RectF(left, top, left + pillW, top + pillH);
        }
        sharedRect.set(best);
        badgePaint.setColor(COLOR_LABEL_BG);
        canvas.drawRoundRect(sharedRect, 7 * dp, 7 * dp, badgePaint);
        strokePaint.setColor(bold ? (textColor & 0x00ffffff) | 0x88000000 : 0xffcfd9e8);
        strokePaint.setStrokeWidth(bold ? 1.1f * dp : 0.8f * dp);
        canvas.drawRoundRect(sharedRect, 7 * dp, 7 * dp, strokePaint);
        textPaint.setColor(textColor);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float baseline = sharedRect.centerY() - (fm.ascent + fm.descent) * 0.5f;
        canvas.drawText(label, sharedRect.left + padX, baseline, textPaint);
        return best;
    }

    private void drawHud(Canvas canvas, int w, int h) {
        if (!summaryBadge.isEmpty()) {
            textPaint.setTextSize(10f * dp);
            textPaint.setFakeBoldText(true);
            float tw = textPaint.measureText(summaryBadge);
            float pad = 7.5f * dp;
            sharedRect.set(w - tw - pad * 2 - 8 * dp, 8 * dp, w - 8 * dp, 26 * dp);
            badgePaint.setColor(0xe6152440);
            canvas.drawRoundRect(sharedRect, 9 * dp, 9 * dp, badgePaint);
            textPaint.setColor(0xffffffff);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            canvas.drawText(summaryBadge, sharedRect.left + pad,
                    sharedRect.centerY() - (fm.ascent + fm.descent) * 0.5f, textPaint);
        }

        if (compactHud) return;
        boolean hasTaxi = false;
        boolean hasTransit = false;
        for (MapLeg leg : legs) {
            if (leg.carpoolTaxi()) hasTaxi = true;
            else hasTransit = true;
        }
        String legend = coordinatePickerListener != null ? "轻触地图任意位置选定集合点 · 双指缩放"
                : hasTaxi && hasTransit ? "橙实线 打车拼车段 · 蓝虚线 公交地铁"
                : hasTaxi ? "橙实线 打车/拼车路线"
                : hasTransit ? "蓝虚线 公共交通路线"
                : "点地标可选点 · 双指缩放拖动";
        textPaint.setTextSize(9.5f * dp);
        textPaint.setFakeBoldText(false);
        float lw = textPaint.measureText(legend);
        float pad = 7.5f * dp;
        sharedRect.set(8 * dp, h - 24 * dp, Math.min(w - 8 * dp, 8 * dp + lw + pad * 2), h - 7 * dp);
        badgePaint.setColor(0xf0ffffff);
        canvas.drawRoundRect(sharedRect, 8 * dp, 8 * dp, badgePaint);
        strokePaint.setColor(0xffcfd9e8);
        strokePaint.setStrokeWidth(0.75f * dp);
        canvas.drawRoundRect(sharedRect, 8 * dp, 8 * dp, strokePaint);
        textPaint.setColor(Ui.MUTED);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        canvas.drawText(legend, sharedRect.left + pad,
                sharedRect.centerY() - (fm.ascent + fm.descent) * 0.5f, textPaint);
    }

    private boolean isHighlighted(String id) {
        return id.equals(originId) || id.equals(destinationId);
    }
}
