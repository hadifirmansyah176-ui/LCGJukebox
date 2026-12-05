package com.musikH.lcgjukebos;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentUris;
import android.content.Context;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Menyiapkan MediaPlayer (setDataSource + prepare) dengan beberapa cara cadangan untuk lagu dari folder/SAF. */
public final class PlaySource {

    private PlaySource() {
    }

    public static void open(MediaPlayer mp, Context ctx, Uri uri) throws IOException {
        StringBuilder log = new StringBuilder();

        // 1) cara standar
        if (viaUri(mp, ctx, uri, log, "1 standar")) {
            return;
        }

        // 2) buka lewat file descriptor dari ContentResolver
        if (viaDescriptor(mp, ctx, uri, log)) {
            return;
        }

        // 3) lagu dari "Audio" pemilih file -> alamat MediaStore yang sama dengan "Semua lagu"
        Uri mediaUri = toMediaStoreUri(uri);
        if (mediaUri != null && viaUri(mp, ctx, mediaUri, log, "3 mediastore")) {
            return;
        }

        // 4) alamat file langsung di penyimpanan (butuh izin musik, sama seperti "Semua lagu")
        File f = toFile(uri);
        if (f != null && f.exists() && viaFile(mp, f, log, "4 file langsung")) {
            return;
        }

        // 5) salin ke cache lalu putar dari file sementara
        if (viaCopy(mp, ctx, uri, log)) {
            return;
        }

        report(ctx, uri, log);
        throw new IOException("Semua cara membuka lagu gagal");
    }

    private static boolean viaUri(MediaPlayer mp, Context ctx, Uri uri, StringBuilder log, String tag) {
        try {
            mp.setDataSource(ctx, uri);
            mp.prepare();
            return true;
        } catch (Exception e) {
            note(log, tag, e);
            safeReset(mp);
            return false;
        }
    }

    private static boolean viaDescriptor(MediaPlayer mp, Context ctx, Uri uri, StringBuilder log) {
        ParcelFileDescriptor pfd = null;
        try {
            pfd = ctx.getContentResolver().openFileDescriptor(uri, "r");
            if (pfd == null) {
                return false;
            }
            mp.setDataSource(pfd.getFileDescriptor());
            mp.prepare();
            return true;
        } catch (Exception e) {
            note(log, "2 descriptor", e);
            safeReset(mp);
            return false;
        } finally {
            if (pfd != null) {
                try {
                    pfd.close();
                } catch (Exception ignore) {
                }
            }
        }
    }

    private static boolean viaFile(MediaPlayer mp, File f, StringBuilder log, String tag) {
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(f);
            mp.setDataSource(fis.getFD());
            mp.prepare();
            return true;
        } catch (Exception e) {
            note(log, tag, e);
            safeReset(mp);
            return false;
        } finally {
            if (fis != null) {
                try {
                    fis.close();
                } catch (Exception ignore) {
                }
            }
        }
    }

    private static boolean viaCopy(MediaPlayer mp, Context ctx, Uri uri, StringBuilder log) {
        File tmp = new File(ctx.getCacheDir(), "putar_sementara");
        try {
            InputStream in = ctx.getContentResolver().openInputStream(uri);
            if (in == null) {
                throw new IOException("openInputStream null");
            }
            OutputStream out = new FileOutputStream(tmp);
            try {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
            } finally {
                out.close();
                in.close();
            }
        } catch (Exception e) {
            note(log, "5 salin cache", e);
            return false;
        }
        return viaFile(mp, tmp, log, "5 putar cache");
    }

    private static Uri toMediaStoreUri(Uri uri) {
        try {
            if (!"com.android.providers.media.documents".equals(uri.getAuthority())) {
                return null;
            }
            String id = DocumentsContract.getDocumentId(uri);
            if (id == null || !id.startsWith("audio:")) {
                return null;
            }
            long n = Long.parseLong(id.substring(6));
            return ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, n);
        } catch (Exception e) {
            return null;
        }
    }

    private static File toFile(Uri uri) {
        try {
            if (!"com.android.externalstorage.documents".equals(uri.getAuthority())) {
                return null;
            }
            String id = DocumentsContract.getDocumentId(uri);
            int i = id.indexOf(':');
            if (i < 0) {
                return null;
            }
            String vol = id.substring(0, i);
            String rel = id.substring(i + 1);
            File base = "primary".equalsIgnoreCase(vol)
                    ? Environment.getExternalStorageDirectory()
                    : new File("/storage/" + vol);
            return new File(base, rel);
        } catch (Exception e) {
            return null;
        }
    }

    private static void safeReset(MediaPlayer mp) {
        try {
            mp.reset();
        } catch (Exception ignore) {
        }
    }

    private static void note(StringBuilder log, String tag, Throwable e) {
        log.append('[').append(tag).append("] ").append(e.getClass().getName());
        if (e.getMessage() != null) {
            log.append(": ").append(e.getMessage());
        }
        StackTraceElement[] st = e.getStackTrace();
        for (int i = 0; i < st.length && i < 4; i++) {
            log.append("\n   at ").append(st[i]);
        }
        Throwable c = e.getCause();
        if (c != null && c != e) {
            log.append("\n   penyebab: ").append(c.getClass().getName()).append(": ").append(c.getMessage());
        }
        log.append('\n');
    }

    private static void report(final Context ctx, Uri uri, StringBuilder log) {
        final String full = "LCG Jukebox - gagal memutar\n"
                + "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + "), "
                + Build.MANUFACTURER + " " + Build.MODEL + "\n"
                + "URI: " + uri + "\n\n" + log;
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                String info = "Detail error disalin ke papan klip, tempel ke chat.";
                try {
                    ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("error", full));
                } catch (Exception e) {
                    info = "Gagal memutar lagu.";
                }
                Toast.makeText(ctx, "Gagal memutar lagu. " + info, Toast.LENGTH_LONG).show();
            }
        });
    }
}
