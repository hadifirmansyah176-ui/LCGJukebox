package com.musikH.lcgjukebos;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.lang.ref.WeakReference;

/** Timer tidur: menjeda pemutaran setelah waktu yang dipilih. Tombol ada di pojok kanan atas. */
public final class SleepTimer {

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static long deadline = 0L;                 // waktu elapsedRealtime saat timer habis; 0 = tidak aktif
    private static WeakReference<PlayerService> service;
    private static WeakReference<TextView> label;
    private static Context appContext;

    private static final Runnable TICK = new Runnable() {
        @Override
        public void run() {
            tick();
        }
    };

    private SleepTimer() {
    }

    // ---------- dipanggil dari PlayerService ----------

    public static void bind(PlayerService s) {
        service = new WeakReference<PlayerService>(s);
        appContext = s.getApplicationContext();
    }

    public static void cancelQuiet() {
        deadline = 0L;
        H.removeCallbacks(TICK);
        updateLabel();
    }

    // ---------- dipanggil dari MainActivity ----------

    public static void attach(final Activity a) {
        try {
            ViewGroup content = (ViewGroup) a.findViewById(android.R.id.content);
            if (content == null || content.findViewWithTag("sleep_timer_bar") != null) {
                return;
            }
            appContext = a.getApplicationContext();
            float d = a.getResources().getDisplayMetrics().density;

            LinearLayout bar = new LinearLayout(a);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setTag("sleep_timer_bar");

            TextView tv = new TextView(a);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(13f);
            tv.setTypeface(null, Typeface.BOLD);
            tv.setVisibility(View.GONE);
            tv.setPadding(0, 0, (int) (6 * d), 0);
            bar.addView(tv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            ImageView btn = new ImageView(a);
            Bitmap bmp = loadIcon(a);
            if (bmp != null) {
                btn.setImageBitmap(bmp);
            } else {
                btn.setImageResource(android.R.drawable.ic_lock_idle_alarm);
            }
            btn.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int pad = (int) (3 * d);
            btn.setPadding(pad, pad, pad, pad);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xFFE6EBFC);
            bg.setCornerRadius(9 * d);
            bg.setStroke((int) (2 * d), 0xFF1B2A6B);
            btn.setBackground(bg);
            btn.setContentDescription("Timer");
            btn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showDialog(a);
                }
            });
            bar.addView(btn, new LinearLayout.LayoutParams((int) (32 * d), (int) (32 * d)));

            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.END);
            lp.topMargin = (int) (2 * d);
            lp.rightMargin = (int) (8 * d);
            content.addView(bar, lp);

            label = new WeakReference<TextView>(tv);
            updateLabel();
            if (deadline != 0L) {
                H.removeCallbacks(TICK);
                H.post(TICK);
            }
        } catch (Exception ignore) {
        }
    }

    private static Bitmap loadIcon(Context c) {
        InputStream in = null;
        try {
            in = c.getAssets().open("ic_timer.png");
            return BitmapFactory.decodeStream(in);
        } catch (Exception e) {
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Exception ignore) {
                }
            }
        }
    }

    // ---------- dialog ----------

    private static void showDialog(final Activity a) {
        boolean active = deadline != 0L;
        String title = active ? "Timer (sisa " + fmt(remaining()) + ")" : "Timer";
        final String[] items = {"10 menit", "15 menit", "30 menit", "1 jam", "Atur sendiri..."};
        AlertDialog.Builder b = new AlertDialog.Builder(a);
        b.setTitle(title);
        b.setItems(items, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                if (which == 0) {
                    start(a, 10);
                } else if (which == 1) {
                    start(a, 15);
                } else if (which == 2) {
                    start(a, 30);
                } else if (which == 3) {
                    start(a, 60);
                } else {
                    askCustom(a);
                }
            }
        });
        b.setNegativeButton("Batalkan timer", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                cancel(a);
            }
        });
        b.setPositiveButton("Tutup", null);
        b.show();
    }

    private static void askCustom(final Activity a) {
        float d = a.getResources().getDisplayMetrics().density;
        final EditText et = new EditText(a);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setHint("Jumlah menit (1-999)");
        et.setSingleLine(true);
        et.setFilters(new InputFilter[]{new InputFilter.LengthFilter(3)});
        FrameLayout box = new FrameLayout(a);
        int p = (int) (20 * d);
        box.setPadding(p, p / 2, p, 0);
        box.addView(et, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        AlertDialog.Builder b = new AlertDialog.Builder(a);
        b.setTitle("Atur sendiri");
        b.setMessage("Pemutaran dijeda setelah berapa menit?");
        b.setView(box);
        b.setPositiveButton("Mulai", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                int m = 0;
                try {
                    m = Integer.parseInt(et.getText().toString().trim());
                } catch (Exception ignore) {
                }
                if (m >= 1 && m <= 999) {
                    start(a, m);
                } else {
                    Toast.makeText(a, "Isi angka 1 sampai 999", Toast.LENGTH_SHORT).show();
                }
            }
        });
        b.setNegativeButton("Batal", null);
        b.show();
    }

    // ---------- logika timer ----------

    private static void start(Context c, int minutes) {
        deadline = SystemClock.elapsedRealtime() + minutes * 60000L;
        H.removeCallbacks(TICK);
        H.post(TICK);
        String teks = minutes == 60 ? "1 jam" : (minutes + " menit");
        Toast.makeText(c, "Timer " + teks + " dimulai. Pemutaran akan dijeda saat habis.", Toast.LENGTH_LONG).show();
    }

    private static void cancel(Context c) {
        boolean was = deadline != 0L;
        cancelQuiet();
        Toast.makeText(c, was ? "Timer dibatalkan" : "Timer tidak aktif", Toast.LENGTH_SHORT).show();
    }

    private static long remaining() {
        return Math.max(0L, deadline - SystemClock.elapsedRealtime());
    }

    private static void tick() {
        if (deadline == 0L) {
            updateLabel();
            return;
        }
        long left = deadline - SystemClock.elapsedRealtime();
        if (left <= 0L) {
            expire();
            return;
        }
        updateLabel();
        H.postDelayed(TICK, Math.min(1000L, left));
    }

    private static void expire() {
        deadline = 0L;
        H.removeCallbacks(TICK);
        PlayerService s = service == null ? null : service.get();
        if (s != null) {
            try {
                if (s.isPlaying()) {
                    s.toggle();
                }
            } catch (Exception ignore) {
            }
        }
        updateLabel();
        if (appContext != null) {
            Toast.makeText(appContext, "Timer selesai. Pemutaran dijeda.", Toast.LENGTH_LONG).show();
        }
    }

    private static void updateLabel() {
        TextView tv = label == null ? null : label.get();
        if (tv == null) {
            return;
        }
        if (deadline == 0L) {
            tv.setVisibility(View.GONE);
        } else {
            tv.setText(fmt(remaining()));
            tv.setVisibility(View.VISIBLE);
        }
    }

    private static String fmt(long ms) {
        long s = (ms + 999L) / 1000L;
        long h = s / 3600L;
        long m = (s % 3600L) / 60L;
        long sec = s % 60L;
        String mm = (m < 10 ? "0" : "") + m;
        String ss = (sec < 10 ? "0" : "") + sec;
        if (h > 0) {
            return h + ":" + mm + ":" + ss;
        }
        return m + ":" + ss;
    }
}
