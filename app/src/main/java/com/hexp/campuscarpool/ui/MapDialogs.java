package com.hexp.campuscarpool.ui;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.hexp.campuscarpool.domain.CampusMap;
import com.hexp.campuscarpool.domain.CampusMap.GeoPoint;
import com.hexp.campuscarpool.domain.CampusMap.MapLeg;
import com.hexp.campuscarpool.domain.Catalog;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Reusable offline map cards, interactive map pickers, full-screen dialogs, and external geo navigation. */
final class MapDialogs {
    record PickedLocation(GeoPoint point, String label) {}

    private MapDialogs() {}

    static LinearLayout createRouteMapCard(Context context, String title, String subtitle,
                                           CampusMapView mapView, int heightDp, Runnable onExpand,
                                           GeoPoint navTarget, String navLabel) {
        LinearLayout card = Ui.card(context, Ui.SURFACE);
        LinearLayout header = Ui.row(context);
        Ui.weight(header, Ui.text(context, title, 16, Ui.INK, true));
        if (onExpand != null) {
            Button expand = Inbox.action(context, "全屏地图", 0, view -> onExpand.run());
            expand.setTextSize(13);
            Ui.fit(header, expand);
        }
        Ui.add(card, header, 0);
        if (subtitle != null && !subtitle.isEmpty()) Ui.caption(card, subtitle);

        LinearLayout.LayoutParams mapLayout = new LinearLayout.LayoutParams(-1, Ui.dp(context, heightDp));
        mapLayout.topMargin = Ui.dp(context, 8);
        card.addView(mapView, mapLayout);

        LinearLayout controls = Ui.row(context);
        Ui.fit(controls, compactTool(context, "放大", view -> mapView.zoomIn()));
        Ui.fit(controls, compactTool(context, "缩小", view -> mapView.zoomOut()));
        Ui.fit(controls, compactTool(context, "复位", view -> mapView.resetView()));
        if (navTarget != null) {
            Ui.weight(controls, new android.view.View(context));
            Ui.fit(controls, compactTool(context, "外部导航", view -> openExternalMap(context, navTarget, navLabel)));
        }
        Ui.add(card, controls, 6);
        return card;
    }

    static void showRouteDialog(Context context, String title, String originId, String destinationId,
                                List<MapLeg> legs, GeoPoint customPin, String customLabel) {
        LinearLayout body = Ui.column(context);
        Ui.pad(body, 14, 10);
        CampusMapView mapView = new CampusMapView(context);
        if (customPin != null) {
            if (legs == null || legs.isEmpty()) {
                mapView.setPinOnly(true);
                mapView.showSharedPinCard(originId, destinationId, java.util.Collections.emptyList(), customPin, customLabel);
            } else {
                mapView.showLocation(originId, destinationId, legs, customPin, customLabel);
            }
        } else if (legs != null && !legs.isEmpty()) {
            mapView.showRoute(originId, destinationId, legs, true);
        } else {
            mapView.showAllPlaces(originId, destinationId);
        }
        body.addView(mapView, new LinearLayout.LayoutParams(-1, Ui.dp(context, 340)));

        LinearLayout tools = Ui.row(context);
        Ui.fit(tools, compactTool(context, "放大", view -> mapView.zoomIn()));
        Ui.fit(tools, compactTool(context, "缩小", view -> mapView.zoomOut()));
        Ui.fit(tools, compactTool(context, "复位视角", view -> mapView.resetView()));
        Ui.add(body, tools, 8);

        GeoPoint navPoint = customPin != null ? customPin : CampusMap.coordinateOf(destinationId);
        String navName = customPin != null
                ? (customLabel == null || customLabel.isEmpty() ? "共享集合点" : customLabel)
                : (destinationId != null ? Catalog.ridePlace(destinationId).name() : Catalog.ORIGIN);
        if (customPin != null) {
            Ui.caption(body, String.format(Locale.US, "坐标：%.5f, %.5f",
                    customPin.latitude(), customPin.longitude()));
        } else if (originId != null && destinationId != null) {
            GeoPoint a = CampusMap.coordinateOf(originId);
            GeoPoint b = CampusMap.coordinateOf(destinationId);
            if (a != null && b != null) {
                Ui.caption(body, Catalog.ridePlace(originId).name() + " → "
                        + Catalog.ridePlace(destinationId).name() + " · " + CampusMap.formatDistance(a, b));
            }
        }

        AlertDialog.Builder dialog = new AlertDialog.Builder(context)
                .setTitle(title)
                .setView(body)
                .setPositiveButton("关闭", null);
        if (navPoint != null) {
            dialog.setNeutralButton("用外部地图打开", (d, which) -> openExternalMap(context, navPoint, navName));
        }
        dialog.show();
    }

    /** Lets a group member tap anywhere on the offline Beijing map to pick a meeting point to send. */
    static void showLocationPickerDialog(Context context, String originId, String destinationId,
                                         List<MapLeg> legs, GeoPoint initialPoint,
                                         Consumer<PickedLocation> onSelected) {
        GeoPoint start = initialPoint != null ? initialPoint
                : (originId != null && CampusMap.coordinateOf(originId) != null
                        ? CampusMap.coordinateOf(originId)
                        : CampusMap.coordinateOf(Catalog.CAMPUS_ID));
        String startName = originId != null ? Catalog.ridePlace(originId).name() : Catalog.ORIGIN;
        final GeoPoint[] chosen = {start};
        final String[] chosenLabel = {startName};

        LinearLayout body = Ui.column(context);
        Ui.pad(body, 14, 10);
        TextView coordView = Ui.text(context, formatPicked(chosen[0], chosenLabel[0]), 13, Ui.PRIMARY, true);
        Ui.add(body, coordView, 0);

        CampusMapView mapView = new CampusMapView(context);
        mapView.showSharedPinCard(originId, destinationId, legs, chosen[0], chosenLabel[0]);
        mapView.setOnCoordinatePickedListener((pt, hint) -> {
            chosen[0] = pt;
            chosenLabel[0] = hint;
            coordView.setText(formatPicked(pt, hint));
        });
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-1, Ui.dp(context, 310));
        mp.topMargin = Ui.dp(context, 8);
        body.addView(mapView, mp);

        LinearLayout quick = Ui.row(context);
        if (originId != null && CampusMap.coordinateOf(originId) != null) {
            String oName = Catalog.ridePlace(originId).name();
            Ui.fit(quick, compactTool(context, "定位" + oName, v -> {
                chosen[0] = CampusMap.coordinateOf(originId);
                chosenLabel[0] = oName;
                mapView.showSharedPinCard(originId, destinationId, legs, chosen[0], oName);
                coordView.setText(formatPicked(chosen[0], oName));
            }));
        }
        if (destinationId != null && CampusMap.coordinateOf(destinationId) != null) {
            String dName = Catalog.ridePlace(destinationId).name();
            Ui.fit(quick, compactTool(context, "定位" + dName, v -> {
                chosen[0] = CampusMap.coordinateOf(destinationId);
                chosenLabel[0] = dName;
                mapView.showSharedPinCard(originId, destinationId, legs, chosen[0], dName);
                coordView.setText(formatPicked(chosen[0], dName));
            }));
        }
        Ui.add(body, quick, 6);

        LinearLayout tools = Ui.row(context);
        Ui.fit(tools, compactTool(context, "放大", v -> mapView.zoomIn()));
        Ui.fit(tools, compactTool(context, "缩小", v -> mapView.zoomOut()));
        Ui.fit(tools, compactTool(context, "全局路线", v ->
                mapView.showLocation(originId, destinationId, legs, chosen[0], chosenLabel[0])));
        Ui.add(body, tools, 2);

        new AlertDialog.Builder(context)
                .setTitle("在地图上选集合点")
                .setView(body)
                .setNegativeButton("取消", null)
                .setPositiveButton("选定该位置", (d, which) -> onSelected.accept(new PickedLocation(chosen[0], chosenLabel[0])))
                .show();
    }

    private static String formatPicked(GeoPoint pt, String label) {
        return String.format(Locale.US, "已选：%s（%.5f, %.5f）", label, pt.latitude(), pt.longitude());
    }

    static void openExternalMap(Context context, GeoPoint point, String label) {
        if (point == null) return;
        String safeLabel = (label == null || label.isEmpty()) ? "校园拼车地点" : label;
        String uri = String.format(Locale.US, "geo:%.5f,%.5f?q=%.5f,%.5f(%s)",
                point.latitude(), point.longitude(), point.latitude(), point.longitude(), Uri.encode(safeLabel));
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(uri));
        try {
            context.startActivity(intent);
        } catch (ActivityNotFoundException ignored) {
            Toast.makeText(context, "当前设备未安装外部地图应用，已在内置离线地图中展示。", Toast.LENGTH_SHORT).show();
        }
    }

    private static Button compactTool(Context context, String label, android.view.View.OnClickListener click) {
        Button button = Inbox.action(context, label, 0, click);
        button.setTextSize(12.5f);
        Ui.pad(button, 8, 4);
        return button;
    }
}
