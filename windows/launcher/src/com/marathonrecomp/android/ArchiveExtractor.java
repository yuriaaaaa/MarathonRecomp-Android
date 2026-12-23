package com.marathonrecomp.android;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;

/**
 * Windows version of the Android app's class of the same name. Zip files are unpacked here; 7z, rar
 * and tar go through Windows' own tar.exe (libarchive), which refuses absolute paths and "..".
 */
final class ArchiveExtractor {
    interface Listener {
        /** Return false to cancel. */
        boolean onProgress(long done, long total);
    }

    static void extract(File archive, File destination, Listener listener) throws IOException {
        Files.createDirectories(destination.toPath());
        if (archive.getName().toLowerCase(Locale.ROOT).endsWith(".zip")) {
            try {
                unzip(archive, destination, listener);
                return;
            } catch (ZipException | IllegalArgumentException e) {
                // An unusual compression method or name encoding: let tar.exe try.
                ModInstaller.deleteRecursively(destination);
                Files.createDirectories(destination.toPath());
            }
        }
        untar(archive, destination, listener);
    }

    private static void unzip(File archive, File destination, Listener listener) throws IOException {
        long total = archive.length();
        Path root = destination.toPath().toAbsolutePath().normalize();
        try (FileInputStream file = new FileInputStream(archive);
             ZipInputStream zip = new ZipInputStream(new BufferedInputStream(file, 1 << 16))) {
            boolean any = false;
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                any = true;
                Path target = root.resolve(entry.getName().replace('\\', '/')).normalize();
                if (!target.startsWith(root))
                    throw new IOException("The archive has a file outside its own folder: " + entry.getName());
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                    continue;
                }
                Files.createDirectories(target.getParent());
                Files.copy(zip, target, StandardCopyOption.REPLACE_EXISTING);
                if (!listener.onProgress(file.getChannel().position(), total))
                    throw new IOException("Cancelled");
            }
            if (!any)
                throw new ZipException("not a zip file");
        }
    }

    private static void untar(File archive, File destination, Listener listener) throws IOException {
        File system = new File(System.getenv().getOrDefault("SystemRoot", "C:\\Windows"), "System32\\tar.exe");
        String tar = system.isFile() ? system.getPath() : "bsdtar";
        File log = File.createTempFile("marathon-unpack", ".log");
        try {
            Process process = new ProcessBuilder(tar, "-xf", archive.getAbsolutePath(), "-C", destination.getAbsolutePath())
                    .redirectErrorStream(true).redirectOutput(log).start();
            process.getOutputStream().close();
            while (!process.waitFor(200, TimeUnit.MILLISECONDS)) {
                if (!listener.onProgress(0, 0)) {
                    process.destroyForcibly().waitFor();
                    throw new IOException("Cancelled");
                }
            }
            if (process.exitValue() != 0) {
                String text = new String(Files.readAllBytes(log.toPath()), StandardCharsets.UTF_8).trim();
                throw new IOException("Windows couldn't unpack it: " + (text.length() > 300 ? text.substring(0, 300) : text));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Cancelled");
        } finally {
            log.delete();
        }
    }

    private ArchiveExtractor() {
    }
}
