package com.carunit.home;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** All launchable apps in a dark grid. Icons load in the background. */
public class AppsActivity extends Activity {
    private static final LruCache<String, Drawable> ICONS = new LruCache<>(300);

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newFixedThreadPool(2);
    private final List<Item> items = new ArrayList<>();
    private GridView grid;
    private Adapter adapter;

    private static final class Item {
        String label;
        ComponentName cn;
    }

    @Override
    protected void onCreate(Bundle state) {
        setTheme(android.R.style.Theme_Material_NoActionBar);
        super.onCreate(state);
        U.init(this);
        Window w = getWindow();
        w.setStatusBarColor(U.BG);
        w.setNavigationBarColor(U.BG);
        w.getDecorView().setBackgroundColor(U.BG);

        LinearLayout root = U.col(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(U.BG);
        root.setPadding(U.u(30), U.u(16), U.u(30), U.u(10));

        LinearLayout head = U.row(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout back = new FrameLayout(this);
        back.setBackground(U.press(0xFF111111, 0xFF222222, 23));
        back.setContentDescription("رجوع");
        back.setClickable(true);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        back.addView(new IconView(this, IconView.BACK, U.ICON), new FrameLayout.LayoutParams(U.u(24), U.u(24), Gravity.CENTER));
        head.addView(back, U.lp(U.u(46), U.u(46)));
        head.addView(U.text(this, "كل التطبيقات", 24, U.TEXT, U.W_MEDIUM), U.m(U.weight(1f), 16, 0, 0, 0));
        head.addView(U.button(this, "إعدادات الواجهة", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(AppsActivity.this, SetupActivity.class));
            }
        }), U.lp(ViewGroup.LayoutParams.WRAP_CONTENT, U.u(46)));
        root.addView(head, U.matchWrap());

        grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(U.u(128));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setVerticalSpacing(U.u(10));
        grid.setHorizontalSpacing(U.u(6));
        grid.setSelector(new ColorDrawable(Color.TRANSPARENT));
        grid.setCacheColorHint(Color.TRANSPARENT);
        grid.setPadding(0, U.u(14), 0, U.u(14));
        grid.setClipToPadding(false);
        adapter = new Adapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                launch(items.get(pos));
            }
        });
        grid.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id) {
                details(items.get(pos).cn.getPackageName());
                return true;
            }
        });
        root.addView(grid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    @Override
    protected void onStart() {
        super.onStart();
        load();
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    private void load() {
        final PackageManager pm = getPackageManager();
        final String self = getPackageName();
        worker.execute(new Runnable() {
            @Override
            public void run() {
                final List<Item> out = new ArrayList<>();
                try {
                    Intent q = new Intent(Intent.ACTION_MAIN);
                    q.addCategory(Intent.CATEGORY_LAUNCHER);
                    for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
                        if (ri.activityInfo == null || self.equals(ri.activityInfo.packageName)) continue;
                        Item it = new Item();
                        it.label = String.valueOf(ri.loadLabel(pm));
                        it.cn = new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name);
                        out.add(it);
                    }
                    final Collator col = Collator.getInstance(new Locale("ar"));
                    Collections.sort(out, new Comparator<Item>() {
                        @Override
                        public int compare(Item a, Item b) {
                            return col.compare(a.label, b.label);
                        }
                    });
                } catch (Throwable ignored) {
                    // show what we have
                }
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        items.clear();
                        items.addAll(out);
                        adapter.notifyDataSetChanged();
                    }
                });
            }
        });
    }

    private void launch(Item it) {
        try {
            Intent i = new Intent(Intent.ACTION_MAIN);
            i.addCategory(Intent.CATEGORY_LAUNCHER);
            i.setComponent(it.cn);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(i);
        } catch (Throwable t) {
            android.widget.Toast.makeText(this, "ما قدرت أفتح التطبيق", android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private void details(String pkg) {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            i.setData(Uri.fromParts("package", pkg, null));
            startActivity(i);
        } catch (Throwable ignored) {
            // no settings page
        }
    }

    private final class Adapter extends BaseAdapter {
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

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout cell;
            ImageView icon;
            TextView label;
            if (convertView == null) {
                cell = U.col(AppsActivity.this);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(U.u(6), U.u(10), U.u(6), U.u(8));
                cell.setBackground(U.press(U.BG, 0, 16));
                icon = new ImageView(AppsActivity.this);
                icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                cell.addView(icon, U.lp(U.u(58), U.u(58)));
                label = U.text(AppsActivity.this, "", 14, 0xFFC4C4C4, U.W_REGULAR);
                label.setGravity(Gravity.CENTER);
                label.setMaxLines(2);
                label.setEllipsize(TextUtils.TruncateAt.END);
                cell.addView(label, U.m(U.matchWrap(), 0, 8, 0, 0));
                cell.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, U.u(122)));
            } else {
                cell = (LinearLayout) convertView;
            }
            icon = (ImageView) cell.getChildAt(0);
            label = (TextView) cell.getChildAt(1);
            Item it = items.get(position);
            label.setText(it.label);
            loadIcon(icon, it.cn);
            return cell;
        }
    }

    private void loadIcon(final ImageView iv, final ComponentName cn) {
        final String key = cn.flattenToShortString();
        iv.setTag(key);
        Drawable cached = ICONS.get(key);
        if (cached != null) {
            Drawable.ConstantState cs = cached.getConstantState();
            iv.setImageDrawable(cs != null ? cs.newDrawable(getResources()) : cached);
            return;
        }
        iv.setImageDrawable(null);
        final PackageManager pm = getPackageManager();
        worker.execute(new Runnable() {
            @Override
            public void run() {
                Drawable d;
                try {
                    d = pm.getActivityIcon(cn);
                } catch (Throwable t) {
                    d = null;
                }
                if (d == null) return;
                final Drawable fd = d;
                ICONS.put(key, fd);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (key.equals(iv.getTag())) iv.setImageDrawable(fd);
                    }
                });
            }
        });
    }
}
