package com.gtq.autosolver;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

public class ScreenCapture {
    private final Context ctx;
    private final MediaProjection projection;

    public ScreenCapture(Context ctx, MediaProjection projection) {
        this.ctx = ctx;
        this.projection = projection;
    }

    public Bitmap capture() throws Exception {
        if (projection == null) throw new Exception("未授权录屏");
        WindowManager wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        DisplayMetrics dm = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        final int width = dm.widthPixels;
        final int height = dm.heightPixels;
        final int density = dm.densityDpi;
        if (width <= 0 || height <= 0) throw new Exception("屏幕尺寸异常");

        final ImageReader reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2);
        HandlerThread ht = new HandlerThread("solver-capture");
        ht.start();
        final Handler handler = new Handler(ht.getLooper());
        final Semaphore sem = new Semaphore(0);
        final Bitmap[] result = new Bitmap[1];
        reader.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
            @Override
            public void onImageAvailable(ImageReader rr) {
                Image img = null;
                try {
                    img = rr.acquireLatestImage();
                    if (img != null) {
                        result[0] = imageToBitmap(img, width, height);
                        sem.release();
                    }
                } catch (Throwable ignored) {
                } finally {
                    if (img != null) try { img.close(); } catch (Throwable ignored) {}
                }
            }
        }, handler);

        VirtualDisplay vd = null;
        try {
            vd = projection.createVirtualDisplay("solver-cap", width, height, density,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    reader.getSurface(), null, handler);
            if (!sem.tryAcquire(5, TimeUnit.SECONDS) || result[0] == null) {
                throw new Exception("截屏超时/失败");
            }
            return result[0];
        } finally {
            if (vd != null) try { vd.release(); } catch (Throwable ignored) {}
            try { reader.close(); } catch (Throwable ignored) {}
            ht.quitSafely();
        }
    }

    private static Bitmap imageToBitmap(Image image, int width, int height) {
        Image.Plane plane = image.getPlanes()[0];
        ByteBuffer buffer = plane.getBuffer();
        int pixelStride = plane.getPixelStride();
        int rowStride = plane.getRowStride();
        int rowPadding = rowStride - pixelStride * width;
        int bmpWidth = width + rowPadding / pixelStride;
        Bitmap bmp = Bitmap.createBitmap(bmpWidth, height, Bitmap.Config.ARGB_8888);
        bmp.copyPixelsFromBuffer(buffer);
        if (bmpWidth != width) {
            Bitmap cropped = Bitmap.createBitmap(bmp, 0, 0, width, height);
            bmp.recycle();
            return cropped;
        }
        return bmp;
    }

    public static byte[] toJpeg(Bitmap src, int maxDim) {
        if (src == null) return null;
        int w = src.getWidth();
        int h = src.getHeight();
        float scale = Math.min(1f, maxDim / (float) Math.max(w, h));
        Bitmap scaled = scale < 1f
                ? Bitmap.createScaledBitmap(src, Math.max(1, Math.round(w * scale)),
                Math.max(1, Math.round(h * scale)), true)
                : src;
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        scaled.compress(Bitmap.CompressFormat.JPEG, 80, bos);
        if (scaled != src) scaled.recycle();
        return bos.toByteArray();
    }
}
