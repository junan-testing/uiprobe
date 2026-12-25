package com.jobmate.uiprobe;

import android.annotation.TargetApi;
import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * 把代码文件直接写到手机 Download/UiProbe 下，不生成压缩包。
 * Android 10+ 使用 MediaStore.Downloads；旧系统写到应用专属下载目录。
 */
final class CodeDownloader {
    private CodeDownloader() {
    }

    static String saveFiles(Context context, String rootDir, Map<String, String> files) {
        if (context == null || files == null || files.isEmpty()) {
            return null;
        }
        String root = safeRoot(rootDir);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (saveToPublicDownloads(context, root, files)) {
                return Environment.DIRECTORY_DOWNLOADS + "/" + root;
            }
            return null;
        }
        return saveToAppDownloads(context, root, files);
    }

    /**
     * 快捷打开批量导出目录。Android 10+ 打开公共 Download 目录；
     * 旧系统打开应用专属外部下载目录。优先直接打开目录，没有文件管理器
     * 支持目录 URI 时退回系统目录选择器并定位到该目录。
     */
    static boolean openExportDirectory(Context context, String rootDir) {
        if (context == null) {
            return false;
        }
        String root = safeRoot(rootDir);
        String relative;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            relative = Environment.DIRECTORY_DOWNLOADS + "/" + root;
        } else {
            File base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            File external = Environment.getExternalStorageDirectory();
            if (base == null || external == null) {
                return false;
            }
            String basePath = base.getAbsolutePath();
            String externalPath = external.getAbsolutePath();
            if (!basePath.startsWith(externalPath + File.separator)) {
                return false;
            }
            relative = basePath.substring(externalPath.length() + 1)
                    + "/" + root;
        }
        Uri directory = DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents", "primary:" + relative);
        Intent open = new Intent(Intent.ACTION_VIEW);
        open.setDataAndType(directory, "vnd.android.document/directory");
        open.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (!(context instanceof Activity)) {
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        try {
            context.startActivity(open);
            return true;
        } catch (RuntimeException ignored) {
            Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            picker.putExtra(DocumentsContract.EXTRA_INITIAL_URI, directory);
            picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (!(context instanceof Activity)) {
                picker.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            try {
                context.startActivity(picker);
                return true;
            } catch (RuntimeException failed) {
                return false;
            }
        }
    }

    @TargetApi(Build.VERSION_CODES.Q)
    private static boolean saveToPublicDownloads(Context context, String root,
                                                  Map<String, String> files) {
        ContentResolver resolver = context.getContentResolver();
        for (Map.Entry<String, String> file : files.entrySet()) {
            String relative = safeRelative(file.getKey());
            int slash = relative.lastIndexOf('/');
            String name = slash >= 0 ? relative.substring(slash + 1) : relative;
            String dir = slash >= 0 ? relative.substring(0, slash) : "";
            if (name.isEmpty()) {
                return false;
            }
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            values.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/" + root
                            + (dir.isEmpty() ? "" : "/" + dir));
            Uri uri = null;
            try {
                uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri == null) {
                    return false;
                }
                try (OutputStream out = resolver.openOutputStream(uri)) {
                    if (out == null) {
                        throw new IOException("打开下载文件失败");
                    }
                    out.write(file.getValue().getBytes(StandardCharsets.UTF_8));
                }
            } catch (IOException | RuntimeException e) {
                if (uri != null) {
                    try {
                        resolver.delete(uri, null, null);
                    } catch (RuntimeException ignored) {
                    }
                }
                return false;
            }
        }
        return true;
    }

    private static String saveToAppDownloads(Context context, String root,
                                             Map<String, String> files) {
        File base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (base == null) {
            base = new File(context.getFilesDir(), Environment.DIRECTORY_DOWNLOADS);
        }
        for (Map.Entry<String, String> file : files.entrySet()) {
            File target = new File(base, root + "/" + safeRelative(file.getKey()));
            File parent = target.getParentFile();
            if (parent == null || (!parent.exists() && !parent.mkdirs())) {
                return null;
            }
            try (FileOutputStream out = new FileOutputStream(target)) {
                out.write(file.getValue().getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                return null;
            }
        }
        return base.getAbsolutePath() + "/" + root;
    }

    private static String safeRoot(String value) {
        String raw = safeRelative(value == null ? "UiProbe" : value);
        return raw.isEmpty() ? "UiProbe" : raw;
    }

    private static String safeRelative(String value) {
        if (value == null) {
            return "";
        }
        String[] parts = value.replace('\\', '/').split("/");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty() || ".".equals(part) || "..".equals(part)) {
                continue;
            }
            String clean = part.replaceAll("[^A-Za-z0-9._\\-]", "_");
            if (clean.isEmpty()) {
                continue;
            }
            if (out.length() > 0) {
                out.append('/');
            }
            out.append(clean);
        }
        return out.toString();
    }
}
