package dev.fangda.lapiseditor;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static dev.fangda.lapiseditor.Ui.*;

final class InventoryAdapter extends BaseAdapter {
    private final List<EditSession.Row> visible = new ArrayList<>();
    private final Ui ui;
    private final ExecutorService images = Executors.newSingleThreadExecutor();
    private final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(6 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap image) { return image.getByteCount(); }
    };
    private EditSession session;
    private String term = "";

    InventoryAdapter(Ui ui) { this.ui = ui; }

    void filter(EditSession data, int tab, int filter, String query) {
        session = data;
        term = Catalog.normalize(query.trim());
        visible.clear();
        List<EditSession.Row> rows = tab == 1 ? data.items : tab == 2 ? data.equipment : data.units;
        for (EditSession.Row r : rows) {
            if (filter == 1 && data.value(r) == 0) continue;
            if (filter == 2 && !data.changed(r)) continue;
            if (filter >= 10 && r.entry.kind != filter) continue;
            if (!term.isEmpty() && !r.entry.search.contains(term)
                    && !(r.entry.kind == Catalog.UNIT && r.key.substring(3).contains(term))) continue;
            visible.add(r);
        }
        // Exact matches first, then material families ahead of related maps and other partial hits.
        if (tab == 1 && filter == 0 && !term.isEmpty() && visible.stream().anyMatch(r -> r.entry.material != null))
            visible.sort((a, b) -> Integer.compare(a.entry.matchRank(term), b.entry.matchRank(term)));
        notifyDataSetChanged();
    }

    void close() { images.shutdownNow(); cache.evictAll(); }
    @Override public int getCount() { return visible.size(); }
    @Override public EditSession.Row getItem(int i) { return visible.get(i); }
    @Override public long getItemId(int i) { return i; }

    @Override public View getView(int pos, View recycled, ViewGroup parent) {
        Cell cell = recycled == null ? new Cell(parent) : (Cell) recycled;
        cell.bind(getItem(pos));
        return cell;
    }

    private final class Cell extends LinearLayout {
        final ImageView icon;
        final TextView fallback, title, meta, amount;
        final Glyph pencil;
        Future<?> request;
        String bound;

        Cell(ViewGroup parent) {
            super(parent.getContext());
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(ui.dp(70));
            ui.pad(this, 16, 9);
            FrameLayout tile = new FrameLayout(getContext());
            tile.setBackground(ui.shape(PANEL, 12, BORDER));
            tile.setClipToOutline(true);
            ui.put(this, tile, 46, 46);
            fallback = ui.line("", 12, DIM, true);
            fallback.setGravity(Gravity.CENTER);
            tile.addView(fallback, new FrameLayout.LayoutParams(-1, -1));
            icon = new ImageView(getContext());
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            tile.addView(icon, new FrameLayout.LayoutParams(-1, -1));

            ui.space(this, 13);
            LinearLayout center = ui.box(true);
            center.setGravity(Gravity.CENTER_VERTICAL);
            addView(center, new LayoutParams(0, -2, 1));
            title = ui.text("", 15, INK, true);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            ui.put(center, title, -1, -2);
            ui.space(center, 5);
            meta = ui.line("", 11.5f, DIM, false);
            ui.put(center, meta, -1, -2);
            ui.space(this, 8);
            amount = ui.line("", 15, INK, true);
            amount.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            amount.setMinWidth(ui.dp(46));
            ui.put(this, amount, -2, -2);
            ui.space(this, 7);
            pencil = ui.icon(EDIT, DIM, 15);
            ui.put(this, pencil, 16, 24);
        }

        void bind(EditSession.Row row) {
            Catalog.Entry e = row.entry;
            boolean changed = session.changed(row);
            boolean unit = e.kind == Catalog.UNIT;
            Enhancement material = e.material;
            int variant = material == null ? -1 : material.variant(term);
            Catalog.Entry display = material == null ? e : material.variants[variant];
            title.setText(display.name);
            String desc = e.category() + "  ·  " + e.id;
            if (unit && session.source != null) {
                String id = row.key.substring(3);
                desc = e.detail + "  ·  " + e.id + "  ·  #" + id.substring(Math.max(0, id.length() - 5));
            }
            if (unit && session.source == null) desc = e.detail + "  ·  " + e.id;
            int val = session.value(row);
            String label = session.source == null ? "—" : ui.number(val);
            if (material != null) {
                desc = material.label + "  ·  " + ui.number(material.gains[variant]) + " 点／个";
                label = session.supportsMaterials ? ui.number(val) + " 点" : "—";
            }
            meta.setText(desc);
            if (unit && e.limit > 0) label = session.source == null ? "上限 " + e.limit : label + " / " + e.limit;
            amount.setText(label);
            amount.setTextColor(changed ? PINK : (val == 0 || !row.editable ? DIM : INK));
            title.setTextColor(changed ? PINK : INK);
            pencil.tint(changed ? PINK : BLUE);
            pencil.setVisibility(row.editable ? VISIBLE : GONE);
            setBackgroundColor(changed ? 0xff271c28 : 0);
            setContentDescription(display.name + "，" + desc + (session.source == null ? "，查看详情"
                    : (unit ? "，等级 " : material != null ? "，通用余额 " : "，数量 ") + label
                    + (changed ? "，已修改" : "")));
            if (request != null) request.cancel(false);
            bound = display.icon;
            fallback.setText(e.category());
            Bitmap cached = cache.get(display.icon);
            icon.setImageBitmap(cached);
            fallback.setVisibility(cached == null ? VISIBLE : GONE);
            if (cached == null && !display.icon.isEmpty() && !images.isShutdown()) {
                request = images.submit(() -> {
                    try (InputStream input = getContext().getAssets().open("icons/" + display.icon + ".webp")) {
                        Bitmap image = BitmapFactory.decodeStream(input);
                        if (image == null) return;
                        cache.put(display.icon, image);
                        post(() -> {
                            if (display.icon.equals(bound)) {
                                icon.setImageBitmap(image);
                                fallback.setVisibility(GONE);
                            }
                        });
                    } catch (IOException ignored) { /* Leave the type badge visible. */ }
                });
            }
        }
    }
}
