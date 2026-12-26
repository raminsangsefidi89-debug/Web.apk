/*
ADB clipboard helper, protocol version 2.

Build (a JDK and an Android framework jar with hidden APIs are required):

  javac -source 1.8 -target 1.8 -cp framework.jar Clip.java -d out
  d8 out/Clip.class --output out/clip.jar

Deploy:
  adb push out/clip.jar /data/local/tmp

The launcher runs:
  ANDROID_ROOT=/system ANDROID_DATA=/data CLASSPATH=/data/local/tmp/clip.jar \
    app_process /system/bin Clip "$@"

Protocol (stdout, one record per line):
  ADB_CLIP_V2 TEXT <utf8-byte-count>
  ADB_CLIP_V2 IMAGE <byte-count>
  ADB_CLIP_V2 EMPTY
  ADB_CLIP_V2 ERROR <message>

TEXT and IMAGE name files below /data/local/tmp.  Using files instead of
stdout keeps arbitrary newlines, Unicode, quotes and binary images intact.
The Windows side pulls those files with adb pull.  No clipboard value is
cleared by a read or by a failed write.
*/

import android.app.ActivityThread;
import android.app.LoadedApk;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.ClipboardManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Looper;
import android.os.Process;
import android.provider.MediaStore;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.nio.charset.Charset;

public class Clip {
    private static final String PREFIX = "ADB_CLIP_V2 ";
    private static final String TEXT_FILE = "/data/local/tmp/adb_clip_text.txt";
    private static final String IMAGE_FILE = "/data/local/tmp/adb_clip_image.bin";
    private static final int MAX_CLIP_BYTES = 16 * 1024 * 1024;
    private static final Charset UTF8 = Charset.forName("UTF-8");

    public static void main(String[] args) {
        (new Clip()).run(args);
    }

    private void run(String[] args) {
        try {
            if (Process.myUid() == 0) {
                // The shell clipboard service expects the shell/system UID.
                Process.setUid(2000);
                Process.setGid(2000);
            }
            Looper.prepareMainLooper();
            ActivityThread actThread = ActivityThread.systemMain();
            Context systemContext = actThread.getSystemContext();
            Context appContext;
            if (Process.myUid() == 2000) {
                LoadedApk pi = actThread.getPackageInfo(
                        "com.android.shell", systemContext.getResources()
                                .getCompatibilityInfo(), Context.CONTEXT_REGISTER_PACKAGE, 0);
                appContext = pi.makeApplication(false, null);
            } else {
                appContext = systemContext;
            }
            ClipboardManager cm = (ClipboardManager)
                    appContext.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null) throw new IOException("Clipboard service is unavailable");

            if (args.length == 1 && "version".equals(args[0])) {
                System.out.println(PREFIX + "VERSION 2");
            } else if (args.length == 0) {
                readClip(cm, appContext);
            } else if (args.length == 2 && "write-text".equals(args[0])) {
                writeText(cm, args[1]);
            } else if (args.length == 2 && "write-image".equals(args[0])) {
                writeImage(cm, appContext, args[1]);
            } else if (args.length == 3 && "write-both".equals(args[0])) {
                writeBoth(cm, appContext, args[1], args[2]);
            } else {
                throw new IOException("Usage: Clip [version | write-text FILE | write-image FILE | write-both TEXT_FILE IMAGE_FILE]");
            }
            System.out.flush();
        } catch (Throwable error) {
            // Keep the machine-readable error on stdout and the trace on stderr.
            String message = error.getClass().getSimpleName();
            if (error.getMessage() != null && error.getMessage().length() > 0) {
                message += ": " + error.getMessage();
            }
            message = message.replace('\n', ' ').replace('\r', ' ');
            System.out.println(PREFIX + "ERROR " + message);
            System.out.flush();
            error.printStackTrace();
            System.exit(2);
        }
        // ART can sleep during app_process shutdown; exit explicitly.
        System.exit(0);
    }

    private void readClip(ClipboardManager cm, Context context) throws Exception {
        delete(TEXT_FILE);
        delete(IMAGE_FILE);
        ClipData clip = cm.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) {
            System.out.println(PREFIX + "EMPTY");
            return;
        }
        ClipData.Item item = clip.getItemAt(0);
        boolean wroteText = false;
        boolean wroteImage = false;

        CharSequence text = item.getText();
        if (text != null) {
            byte[] bytes = text.toString().getBytes(UTF8);
            if (bytes.length > MAX_CLIP_BYTES) throw new IOException("Clipboard text is too large");
            writeBytes(TEXT_FILE, bytes);
            System.out.println(PREFIX + "TEXT " + bytes.length);
            wroteText = true;
        }

        Bitmap bitmap = readBitmapReflectively(item);
        if (bitmap != null) {
            writeBitmap(IMAGE_FILE, bitmap);
            long size = new File(IMAGE_FILE).length();
            System.out.println(PREFIX + "IMAGE " + size);
            wroteImage = true;
            // Do not recycle this bitmap: an OEM getBitmap() implementation may
            // return the very object still owned by ClipboardManager.
        } else {
            Uri uri = item.getUri();
            if (uri != null) {
                long size = copyUriToFile(context, uri, IMAGE_FILE);
                boolean imageMime = hasImageMime(clip);
                if (size > 0 && (imageMime || isImageFile(IMAGE_FILE))) {
                    System.out.println(PREFIX + "IMAGE " + size);
                    wroteImage = true;
                } else {
                    // A text/uri-list is not an image.  Remove the temporary
                    // payload and let coerceToText below preserve its text form.
                    delete(IMAGE_FILE);
                }
            }
        }

        if (!wroteText && !wroteImage) {
            CharSequence coerced = item.coerceToText(context);
            if (coerced != null) {
                byte[] bytes = coerced.toString().getBytes(UTF8);
                if (bytes.length > MAX_CLIP_BYTES) throw new IOException("Clipboard text is too large");
                writeBytes(TEXT_FILE, bytes);
                System.out.println(PREFIX + "TEXT " + bytes.length);
                wroteText = true;
            }
        }
        if (!wroteText && !wroteImage) {
            System.out.println(PREFIX + "EMPTY");
        }
    }

    private boolean isImageFile(String path) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, options);
        return options.outWidth > 0 && options.outHeight > 0 &&
                options.outMimeType != null && options.outMimeType.startsWith("image/");
    }

    private boolean hasImageMime(ClipData clip) {
        if (clip.getDescription() == null) return false;
        int count = clip.getDescription().getMimeTypeCount();
        for (int i = 0; i < count; ++i) {
            String type = clip.getDescription().getMimeType(i);
            if (type != null && type.startsWith("image/")) return true;
        }
        return false;
    }

    private Bitmap readBitmapReflectively(ClipData.Item item) {
        // Some OEM/framework builds expose ClipData.Item.getBitmap().  AOSP
        // normally exposes a URI instead, so keep this as a compatibility path.
        try {
            Method method = item.getClass().getMethod("getBitmap");
            Object value = method.invoke(item);
            if (value instanceof Bitmap) return (Bitmap) value;
        } catch (Throwable ignored) {
            // URI fallback below.
        }
        return null;
    }

    private long copyUriToFile(Context context, Uri uri, String destination) throws IOException {
        InputStream input = null;
        OutputStream output = null;
        try {
            String scheme = uri.getScheme();
            if ("file".equals(scheme) && uri.getPath() != null) {
                input = new FileInputStream(uri.getPath());
            } else {
                input = context.getContentResolver().openInputStream(uri);
            }
            if (input == null) throw new IOException("Cannot open clipboard image URI");
            output = new FileOutputStream(destination);
            byte[] buffer = new byte[32768];
            long total = 0;
            int count;
            while ((count = input.read(buffer)) != -1) {
                total += count;
                if (total > MAX_CLIP_BYTES) throw new IOException("Clipboard image is too large");
                output.write(buffer, 0, count);
            }
            output.flush();
            return total;
        } finally {
            close(input);
            close(output);
        }
    }

    private void writeText(ClipboardManager cm, String path) throws Exception {
        byte[] bytes = readBoundedFile(path);
        if (bytes.length == 0) throw new IOException("Empty text is not written");
        String text = new String(bytes, UTF8);
        cm.setPrimaryClip(ClipData.newPlainText("ADB Clipboard", text));
        System.out.println(PREFIX + "OK TEXT");
    }

    private void writeImage(ClipboardManager cm, Context context, String path) throws Exception {
        File file = new File(path);
        if (file.length() == 0 || file.length() > MAX_CLIP_BYTES) {
            throw new IOException("Image file is empty or too large");
        }
        Bitmap bitmap = BitmapFactory.decodeFile(path);
        if (bitmap == null) throw new IOException("Android cannot decode the image");
        ClipData clip = makeBitmapClipReflectively(bitmap);
        if (clip == null) clip = makeMediaStoreClip(context, bitmap);
        if (clip == null) {
            throw new IOException("This Android version cannot publish an image clip; " +
                    "enable storage permission or use a framework with bitmap clipboard support");
        }
        cm.setPrimaryClip(clip);
        System.out.println(PREFIX + "OK IMAGE");
    }

    private void writeBoth(ClipboardManager cm, Context context,
                           String textPath, String imagePath) throws Exception {
        byte[] textBytes = readBoundedFile(textPath);
        if (textBytes.length == 0) throw new IOException("Empty text is not written");
        String text = new String(textBytes, UTF8);
        File imageFile = new File(imagePath);
        if (imageFile.length() == 0 || imageFile.length() > MAX_CLIP_BYTES) {
            throw new IOException("Image file is empty or too large");
        }
        Bitmap bitmap = BitmapFactory.decodeFile(imagePath);
        if (bitmap == null) throw new IOException("Android cannot decode the image");
        // AOSP's complex Item constructor keeps text and a content URI in one
        // clip.  This avoids the text write overwriting the image write.
        ClipData imageClip = makeMediaStoreClip(context, bitmap);
        if (imageClip == null || imageClip.getItemCount() == 0 ||
                imageClip.getItemAt(0).getUri() == null) {
            throw new IOException("This Android version cannot publish a combined text/image clip");
        }
        Uri uri = imageClip.getItemAt(0).getUri();
        ClipData.Item item = new ClipData.Item(text, null, uri);
        ClipData clip = new ClipData("ADB Clipboard",
                new String[] {"text/plain", "image/png"}, item);
        cm.setPrimaryClip(clip);
        System.out.println(PREFIX + "OK BOTH");
    }

    private ClipData makeBitmapClipReflectively(Bitmap bitmap) {
        try {
            Method method = ClipData.class.getMethod(
                    "newBitmap", CharSequence.class, Bitmap.class);
            Object value = method.invoke(null, "ADB Clipboard", bitmap);
            if (value instanceof ClipData) return (ClipData) value;
        } catch (Throwable ignored) {
            // Standard AOSP uses a content URI instead.
        }
        return null;
    }

    private ClipData makeMediaStoreClip(Context context, Bitmap bitmap) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, "ADB Clipboard.png");
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        if (Build.VERSION.SDK_INT >= 29) {
            values.put(MediaStore.Images.Media.IS_PENDING, 1);
        }
        Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) return null;
        boolean complete = false;
        try {
            OutputStream output = resolver.openOutputStream(uri);
            if (output == null) throw new IOException("Cannot open MediaStore output");
            try {
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                    throw new IOException("Cannot encode clipboard image");
                }
                output.flush();
            } finally {
                close(output);
            }
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues done = new ContentValues();
                done.put(MediaStore.Images.Media.IS_PENDING, 0);
                resolver.update(uri, done, null, null);
            }
            complete = true;
            return ClipData.newUri(resolver, "ADB Clipboard", uri);
        } finally {
            if (!complete) {
                try { resolver.delete(uri, null, null); } catch (Throwable ignored) { }
            }
        }
    }

    private void writeBitmap(String path, Bitmap bitmap) throws IOException {
        OutputStream output = new FileOutputStream(path);
        try {
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                throw new IOException("Cannot encode clipboard bitmap");
            }
            output.flush();
        } finally {
            close(output);
        }
    }

    private byte[] readBoundedFile(String path) throws IOException {
        InputStream input = new FileInputStream(path);
        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[32768];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (output.size() + count > MAX_CLIP_BYTES) {
                    throw new IOException("Clipboard file is too large");
                }
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
        } finally {
            close(input);
        }
    }

    private void writeBytes(String path, byte[] bytes) throws IOException {
        OutputStream output = new FileOutputStream(path);
        try {
            output.write(bytes);
            output.flush();
        } finally {
            close(output);
        }
    }

    private void delete(String path) {
        File file = new File(path);
        if (file.exists() && !file.delete()) {
            // A stale file must never be pulled as a successful new clip.
            try { new FileOutputStream(path).close(); } catch (Throwable ignored) { }
        }
    }

    private void close(InputStream stream) {
        if (stream != null) try { stream.close(); } catch (Throwable ignored) { }
    }

    private void close(OutputStream stream) {
        if (stream != null) try { stream.close(); } catch (Throwable ignored) { }
    }
}
