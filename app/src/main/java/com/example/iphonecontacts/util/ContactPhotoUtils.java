package com.example.iphonecontacts.util;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * Decodes, orients, and downscales user-selected images for contact photos without OOM.
 */
public final class ContactPhotoUtils {

    private static final int MAX_PHOTO_DIMENSION = 720;
    private static final int JPEG_QUALITY = 86;

    private ContactPhotoUtils() {
    }

    @Nullable
    public static byte[] decodeAndCompressContactPhoto(@NonNull Context context, @NonNull Uri uri) {
        try {
            Bitmap bitmap;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                bitmap = decodeWithImageDecoder(context.getContentResolver(), uri);
            } else {
                bitmap = decodeLegacy(context.getContentResolver(), uri);
            }
            if (bitmap == null) {
                return null;
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, baos);
            if (!bitmap.isRecycled()) {
                bitmap.recycle();
            }
            return baos.toByteArray();
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static Bitmap decodeWithImageDecoder(@NonNull ContentResolver cr, @NonNull Uri uri)
            throws Exception {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return null;
        }
        ImageDecoder.Source source = ImageDecoder.createSource(cr, uri);
        return ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
            int width = info.getSize().getWidth();
            int height = info.getSize().getHeight();
            int longest = Math.max(width, height);
            if (longest > MAX_PHOTO_DIMENSION) {
                float scale = (float) MAX_PHOTO_DIMENSION / longest;
                decoder.setTargetSize(
                        Math.max(1, Math.round(width * scale)),
                        Math.max(1, Math.round(height * scale)));
            }
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
    }

    @Nullable
    private static Bitmap decodeLegacy(@NonNull ContentResolver cr, @NonNull Uri uri)
            throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream is = cr.openInputStream(uri)) {
            if (is == null) {
                return null;
            }
            BitmapFactory.decodeStream(is, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }

        int sampleSize = 1;
        int longest = Math.max(bounds.outWidth, bounds.outHeight);
        while (longest / sampleSize > MAX_PHOTO_DIMENSION * 2) {
            sampleSize *= 2;
        }

        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sampleSize;
        Bitmap decoded;
        try (InputStream is = cr.openInputStream(uri)) {
            if (is == null) {
                return null;
            }
            decoded = BitmapFactory.decodeStream(is, null, opts);
        }
        if (decoded == null) {
            return null;
        }

        int orientation = readExifOrientation(cr, uri);
        Bitmap oriented = applyExifOrientation(decoded, orientation);
        if (oriented != decoded && !decoded.isRecycled()) {
            decoded.recycle();
        }

        int maxDim = Math.max(oriented.getWidth(), oriented.getHeight());
        if (maxDim > MAX_PHOTO_DIMENSION) {
            float scale = (float) MAX_PHOTO_DIMENSION / maxDim;
            Bitmap scaled = Bitmap.createScaledBitmap(
                    oriented,
                    Math.max(1, Math.round(oriented.getWidth() * scale)),
                    Math.max(1, Math.round(oriented.getHeight() * scale)),
                    true);
            if (scaled != oriented && !oriented.isRecycled()) {
                oriented.recycle();
            }
            return scaled;
        }
        return oriented;
    }

    private static int readExifOrientation(@NonNull ContentResolver cr, @NonNull Uri uri) {
        try (InputStream is = cr.openInputStream(uri)) {
            if (is == null) {
                return ExifInterface.ORIENTATION_NORMAL;
            }
            ExifInterface exif = new ExifInterface(is);
            return exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        } catch (Exception ignored) {
            return ExifInterface.ORIENTATION_NORMAL;
        }
    }

    @NonNull
    private static Bitmap applyExifOrientation(@NonNull Bitmap source, int orientation) {
        Matrix matrix = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_ROTATE_90:
                matrix.postRotate(90f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_180:
                matrix.postRotate(180f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_270:
                matrix.postRotate(270f);
                break;
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                matrix.preScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                matrix.preScale(1f, -1f);
                break;
            default:
                return source;
        }
        return Bitmap.createBitmap(source, 0, 0, source.getWidth(), source.getHeight(), matrix, true);
    }
}
