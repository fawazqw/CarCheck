package com.carunit.check;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Rows for the apps page. Icons load in the background so scrolling stays smooth. */
final class AppsAdapter extends BaseAdapter {
    interface OnOpen {
        void open(Model.AppItem item);
    }

    private static final LruCache<String, Drawable> ICONS = new LruCache<>(400);
    private static final ExecutorService LOADER = Executors.newFixedThreadPool(2);

    private final Context ctx;
    private final List<Model.AppItem> items;
    private final OnOpen onOpen;
    private final Handler main = new Handler(Looper.getMainLooper());

    AppsAdapter(Context ctx, List<Model.AppItem> items, OnOpen onOpen) {
        this.ctx = ctx;
        this.items = items;
        this.onOpen = onOpen;
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public Object getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    private static final class Holder {
        View strip;
        ImageView icon;
        TextView name;
        TextView pkg;
        TextView badges;
        TextView advice;
        TextView button;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        Holder h;
        View rowView = convertView;
        if (rowView == null) {
            h = new Holder();
            LinearLayout outer = new LinearLayout(ctx);
            outer.setOrientation(LinearLayout.VERTICAL);
            outer.setPadding(0, 0, 0, Ui.u(10));

            LinearLayout row = Ui.row(ctx);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(Ui.box(Ui.SURFACE, Ui.BORDER, 18));
            row.setPadding(Ui.u(16), Ui.u(14), Ui.u(16), Ui.u(14));

            h.strip = new View(ctx);
            row.addView(h.strip, Ui.margins(Ui.lp(Ui.u(6), Ui.u(56)), 0, 0, 14, 0));

            h.icon = new ImageView(ctx);
            h.icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            row.addView(h.icon, Ui.margins(Ui.lp(Ui.u(48), Ui.u(48)), 0, 0, 16, 0));

            LinearLayout texts = Ui.col(ctx);
            LinearLayout nameRow = Ui.row(ctx);
            nameRow.setGravity(Gravity.CENTER_VERTICAL);
            h.name = Ui.text(ctx, "", 20, Ui.TEXT, Ui.W_BOLD);
            h.name.setSingleLine(true);
            h.name.setEllipsize(TextUtils.TruncateAt.END);
            nameRow.addView(h.name, Ui.wrap());
            h.pkg = Ui.text(ctx, "", 13, Ui.TEXT3, Ui.W_REGULAR);
            h.pkg.setSingleLine(true);
            h.pkg.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            h.pkg.setTextDirection(View.TEXT_DIRECTION_LTR);
            nameRow.addView(h.pkg, Ui.margins(Ui.weight(1f), 12, 0, 0, 0));
            texts.addView(nameRow, Ui.matchWrap());

            h.badges = Ui.text(ctx, "", 15, Ui.TEXT2, Ui.W_REGULAR);
            texts.addView(h.badges, Ui.margins(Ui.matchWrap(), 0, 4, 0, 0));
            h.advice = Ui.text(ctx, "", 16, Ui.TEXT2, Ui.W_REGULAR);
            texts.addView(h.advice, Ui.margins(Ui.matchWrap(), 0, 4, 0, 0));
            row.addView(texts, Ui.weight(1f));

            h.button = Ui.button(ctx, "صفحة التطبيق", false, null);
            row.addView(h.button, Ui.margins(Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.u(52)), 16, 0, 0, 0));

            outer.addView(row, Ui.matchWrap());
            outer.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            outer.setTag(h);
            rowView = outer;
        } else {
            h = (Holder) rowView.getTag();
        }

        final Model.AppItem it = items.get(position);
        h.strip.setBackground(Ui.box(Ui.levelColor(it.level), 0, 3));
        h.name.setText(it.label);
        h.pkg.setText(it.pkg);
        h.badges.setText(it.badges);
        h.badges.setVisibility(it.badges.length() > 0 ? View.VISIBLE : View.GONE);
        h.advice.setText(it.advice);
        h.advice.setTextColor(it.level == Model.BAD ? Ui.BAD : it.level == Model.WARN ? Ui.WARN : Ui.TEXT3);
        h.button.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onOpen != null) onOpen.open(it);
            }
        });
        loadIcon(h.icon, it.pkg);
        return rowView;
    }

    private void loadIcon(final ImageView iv, final String pkg) {
        iv.setTag(pkg);
        Drawable cached = ICONS.get(pkg);
        if (cached != null) {
            Drawable.ConstantState cs = cached.getConstantState();
            iv.setImageDrawable(cs != null ? cs.newDrawable(ctx.getResources()) : cached);
            return;
        }
        iv.setImageDrawable(null);
        final Context app = ctx.getApplicationContext();
        LOADER.execute(new Runnable() {
            @Override
            public void run() {
                Drawable d = null;
                try {
                    d = app.getPackageManager().getApplicationIcon(pkg);
                } catch (Throwable ignored) {
                    d = null;
                }
                if (d == null) return;
                final Drawable fd = d;
                ICONS.put(pkg, fd);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (pkg.equals(iv.getTag())) iv.setImageDrawable(fd);
                    }
                });
            }
        });
    }
}
