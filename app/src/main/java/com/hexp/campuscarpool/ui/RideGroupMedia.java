package com.hexp.campuscarpool.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;

import androidx.core.content.FileProvider;

import com.hexp.campuscarpool.domain.GroupDraft;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.UUID;

final class RideGroupMedia {
    private static final String CAPTURE_DIR = "ride_group_capture";
    private static final int MAX_PHOTO_SIDE = 1600;
    private static final long MAX_SOURCE_PIXELS = 120_000_000L;

    private RideGroupMedia() {}

    static File prepareCameraFile(Context context) throws IOException {
        File directory = directory(context.getCacheDir(), CAPTURE_DIR);
        return File.createTempFile("capture-", ".jpg", directory);
    }

    static File cameraFile(Context context, String name) {
        if (name == null || !name.matches("capture-[a-zA-Z0-9_-]{1,80}\\.jpg")) return null;
        return new File(new File(context.getCacheDir(), CAPTURE_DIR), name);
    }

    static Uri cameraUri(Context context, File file) {
        return FileProvider.getUriForFile(context, context.getPackageName() + ".ride-group-camera", file);
    }

    static String importPhoto(Context context, Uri uri, File captured) throws IOException {
        ImageDecoder.Source source;
        if (captured != null) {
            source = ImageDecoder.createSource(captured);
        } else if (uri != null && "content".equals(uri.getScheme())) {
            source = ImageDecoder.createSource(context.getContentResolver(), uri);
        } else {
            throw new IOException("No selected image");
        }
        Bitmap image = decode(source, MAX_PHOTO_SIDE);
        File file = new File(directory(context.getCacheDir(), GroupDraft.PHOTO_DIRECTORY),
                UUID.randomUUID() + ".jpg");
        boolean complete = false;
        try {
            try (FileOutputStream output = new FileOutputStream(file)) {
                // Re-encode the pixels rather than persisting a URI or the source EXIF metadata.
                if (!image.compress(Bitmap.CompressFormat.JPEG, 88, output)) {
                    throw new IOException("Could not encode photo");
                }
            }
            complete = true;
            return GroupDraft.PHOTO_DIRECTORY + "/" + file.getName();
        } finally {
            image.recycle();
            if (!complete) discard(file);
        }
    }

    static Uri draftUri(Context context, String path) {
        // Consumed only by CommunityService in this process, never sent to another app.
        return Uri.fromFile(storedFile(context, path));
    }

    static Bitmap preview(File file, int maximum) throws IOException {
        if (file == null || !file.isFile()) throw new IOException("Missing group photo");
        return decode(ImageDecoder.createSource(file), maximum);
    }

    static void discardDraft(Context context, String path) {
        discard(storedFile(context, path));
    }

    static void discard(File file) {
        if (file != null) file.delete();
    }

    static File storedFile(Context context, String path) {
        return GroupDraft.isPhotoPath(path) ? new File(context.getCacheDir(), path) : null;
    }

    private static File directory(File root, String name) throws IOException {
        File path = new File(root, name);
        if (!path.isDirectory() && !path.mkdirs()) throw new IOException("Could not create media directory");
        return path;
    }

    private static Bitmap decode(ImageDecoder.Source source, int maximum) throws IOException {
        return ImageDecoder.decodeBitmap(source, (decoder, info, ignored) -> {
            int w = info.getSize().getWidth();
            int h = info.getSize().getHeight();
            if (w <= 0 || h <= 0 || (long) w * h > MAX_SOURCE_PIXELS) {
                throw new IllegalArgumentException("Invalid or oversized image");
            }
            double scale = Math.min(1.0, maximum / (double) Math.max(w, h));
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            decoder.setTargetSize(Math.max(1, (int) Math.round(w * scale)), Math.max(1, (int) Math.round(h * scale)));
        });
    }
}
