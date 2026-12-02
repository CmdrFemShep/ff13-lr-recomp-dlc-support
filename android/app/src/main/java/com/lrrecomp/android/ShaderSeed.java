package com.lrrecomp.android;

import android.content.Context;
import android.content.res.AssetManager;
import android.util.Log;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;

/**
 * Seeds the game's shader cache from the APK (assets/shader_seed, packed by
 * tools/build_release_apk.sh from a cache collected by playing through the game): the shaders
 * (5351081B.xsh), the shader + render state combinations (5351081B.fbo.vk.xpso) and the pixel
 * shader metadata (5351081B.psmeta). With them, the first start compiles every shader the game
 * uses at the title, behind the shader screen (LrPrecompileNotice), instead of on first sight: on
 * a fresh install the title drew garbled, menus came up as white boxes until their shaders were
 * built, and every new area stuttered. The driver's own cache (vk.pipelinecache) is never
 * bundled: it only fits one GPU and driver build.
 *
 * Copied before the game starts when the device's cache holds fewer shaders than the bundled one
 * (a fresh install, or one that ran only briefly), once per bundled seed (shader_seed.stamp); a
 * bigger cache from the player's own play is kept. The private quickstart derives its seed from
 * the builder's own ISO. Its render-state descriptions (.xpso) are optional: only a runtime
 * capture can supply those, while the offline scanner supplies shaders and pixel metadata.
 */
final class ShaderSeed {
    private static final String TAG = "LRShaderSeed";
    private static final String DIR = "shader_seed";
    private static final String XSH = "5351081B.xsh";
    /** The shaders last: an interrupted copy leaves the old, smaller .xsh, so it runs again. */
    private static final String XPSO = "5351081B.fbo.vk.xpso";

    interface Source { InputStream open(String path) throws IOException; }

    private ShaderSeed() {}

    /**
     * Cold async draws can skip one-time guest UI texture creation. A new seed or a cache with
     * no recorded pipelines therefore bootstraps synchronously for this run. Later launches use
     * normal async compilation once their own runtime has populated the descriptions.
     */
    static boolean needsSynchronousBootstrap(File cacheRoot, boolean seeded) {
        File descriptions = new File(cacheRoot, "shaders/shareable/" + XPSO);
        // SDK header: magic, graphics API, version (three uint32 values).
        return seeded || !descriptions.isFile() || descriptions.length() <= 12;
    }

    /**
     * {@code cacheRoot} is the runtime's --cache_root; the cache is in shaders/shareable. True when
     * the seed was copied in: this start loads and compiles it (BootOverlay says so).
     */
    static boolean install(Context context, File cacheRoot) {
        AssetManager assets = context.getAssets();
        try {
            return install(assets::open, cacheRoot, Arrays.asList(assets.list(DIR)).contains(XPSO));
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "shader cache not seeded", e);
            return false;
        }
    }

    /** Package-private seam for synthetic host checks, without game shader data. */
    static boolean install(Source assets, File cacheRoot, boolean hasPipelineDescriptions) throws IOException {
        // assets/shader_seed/stamp.txt: "<sha256 prefix of the .xsh> <its size in bytes>".
        String stamp;
        try (InputStream in = assets.open(DIR + "/stamp.txt")) {
            stamp = new String(readAll(in), StandardCharsets.US_ASCII).trim();
        } catch (IOException e) {
            return false;  // No seed in this build.
        }
        File dir = new File(cacheRoot, "shaders/shareable");
        File stampFile = new File(dir, "shader_seed.stamp");
        try {
            if (stampFile.isFile()
                    && stamp.equals(new String(Files.readAllBytes(stampFile.toPath()), StandardCharsets.US_ASCII).trim()))
                return false;
            String[] parts = stamp.split("\\s+");
            if (parts.length != 2 || !parts[0].matches("[0-9a-fA-F]{16}") || !parts[1].matches("[0-9]+"))
                throw new IOException("Invalid shader seed stamp");
            long seedSize = Long.parseLong(parts[1]);
            if (seedSize <= 0) throw new IOException("Empty shader seed");
            File xsh = new File(dir, XSH);
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create " + dir);
            final long had = xsh.length();
            boolean seeded = false;
            if (had < seedSize) {
                long start = System.nanoTime();
                copy(assets, DIR + "/5351081B.psmeta", new File(dir, "5351081B.psmeta"));
                if (hasPipelineDescriptions) copy(assets, DIR + "/" + XPSO, new File(dir, XPSO));
                copy(assets, DIR + "/" + XSH, xsh, seedSize); // Last: failed copies retry next start.
                seeded = true;
                Log.i(TAG, "shader cache seeded from the APK (" + seedSize + " bytes of shaders, had "
                    + had + ") in " + (System.nanoTime() - start) / 1000000 + " ms");
            } else {
                Log.i(TAG, "shader cache kept: " + had + " bytes of shaders, seed " + seedSize);
            }
            try (OutputStream out = new FileOutputStream(stampFile)) {
                out.write((stamp + "\n").getBytes(StandardCharsets.US_ASCII));
            }
            return seeded;
        } catch (NumberFormatException e) {
            throw new IOException("Invalid shader seed size", e);
        }
    }

    /** Through a temporary file, so a cut-short copy never leaves a truncated cache file. */
    private static void copy(Source assets, String asset, File target) throws IOException {
        copy(assets, asset, target, -1);
    }

    private static void copy(Source assets, String asset, File target, long expectedSize) throws IOException {
        File tmp = new File(target.getPath() + ".seed");
        try {
            try (InputStream in = assets.open(asset); OutputStream out = new FileOutputStream(tmp)) {
                byte[] buffer = new byte[1 << 20];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            }
            if (expectedSize >= 0 && tmp.length() != expectedSize)
                throw new IOException("Shader seed size differs from stamp");
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp.toPath());
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        return out.toByteArray();
    }
}
