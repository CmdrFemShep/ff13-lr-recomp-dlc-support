package com.lrrecomp.android;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Imports only the DLC supplied by the builder into a private APK. The public source/release
 * contains no owned_dlc assets; tools/prepare_owned_dlc.cjs creates them locally from the
 * builder's matching original containers. The normal native startup creates the USA aliases.
 */
final class OwnedDlcInstaller {
    static final String ASSET_DIR = "owned_dlc/";
    static final String BASE = "0000000000000000/5351081B/";
    private static final long MAX_BYTES = 200L * 1024 * 1024;
    private static final int MAX_FILES = 54;
    private static final LinkOption[] NOFOLLOW = { LinkOption.NOFOLLOW_LINKS };
    private static final Map<String, String> PACKS = new HashMap<>();
    static {
        PACKS.put("25094DC649BFF935AE16038B471CF29766C6685C53", "0000001");
        PACKS.put("70B94D3CD7C5CD4A546902087356F279C9DE7B5C53", "0000002");
        PACKS.put("D9C56B66F61153F14AFD7CBF7AA31FB6EE0F80E353", "0000003");
        PACKS.put("1BB2B8A929615BAEC25B293625EA2C9B3C8BD62953", "0000004");
        PACKS.put("9D8A1D0AD40C07492C01ECCFA6B70D280BF6F6C653", "0000006");
        PACKS.put("9268DFE0E320D8B65CD04BCBF0F78E6B7D28A9BC53", "0000009");
        PACKS.put("83390E42A6FDEE760278559CE66649F64C09101D53", "0000010");
        PACKS.put("9251120B48236631B2EEF29B796AEC8FF633EA1C53", "0000012");
        PACKS.put("92D82C27E5EEAA0CE88929E387E2442FF208425253", "0000016");
    }

    interface Assets { InputStream open(String path) throws IOException; }
    interface Publisher { void move(Path source, Path target) throws IOException; }

    static final class Result {
        final boolean bundled;
        final int installedFiles;
        Result(boolean bundled, int installedFiles) {
            this.bundled = bundled;
            this.installedFiles = installedFiles;
        }
    }

    private static final class Entry {
        final String path, sha256, pack;
        final long size;
        final boolean header;
        Path target, staged;
        Entry(String path, long size, String sha256, String pack, boolean header) {
            this.path = path; this.size = size; this.sha256 = sha256;
            this.pack = pack; this.header = header;
        }
    }

    private OwnedDlcInstaller() {}

    /** Called on SDL's startup worker, before native guest execution, like ShaderSeed.install. */
    static Result install(Context context, File userRoot) throws IOException {
        return install(path -> context.getAssets().open(path), userRoot, Files::move);
    }

    /** All assets and existing destinations are checked before publishing even one new file. */
    static synchronized Result install(Assets assets, File userRoot, Publisher publisher) throws IOException {
        byte[] manifest;
        try (InputStream input = assets.open(ASSET_DIR + "manifest.json")) {
            manifest = readBounded(input, 128 * 1024);
        } catch (FileNotFoundException absent) {
            return new Result(false, 0);
        }
        List<Entry> entries = parseManifest(manifest);
        Path root = userRoot.toPath().toAbsolutePath().normalize();
        if (Files.isSymbolicLink(root)) throw new IOException("DLC user root is a symbolic link");
        Files.createDirectories(root);
        if (!Files.isDirectory(root, NOFOLLOW)) throw new IOException("DLC user root is not a directory");

        List<Entry> missing = new ArrayList<>();
        for (Entry entry : entries) {
            entry.target = root.resolve(entry.path);
            checkParents(root, entry.target.getParent(), false, null);
            if (Files.exists(entry.target, NOFOLLOW)) {
                if (!matches(entry.target, entry))
                    throw new IOException("Existing DLC file differs; it was not overwritten: " + entry.path);
            } else {
                missing.add(entry);
            }
        }
        if (missing.isEmpty()) return new Result(true, 0);

        Path stage = Files.createTempDirectory(root, ".owned-dlc-");
        List<Path> createdDirectories = new ArrayList<>();
        List<Entry> published = new ArrayList<>();
        try {
            int index = 0;
            for (Entry entry : missing) {
                entry.staged = stage.resolve(Integer.toString(index++));
                try (InputStream input = assets.open(ASSET_DIR + entry.path);
                     OutputStream output = Files.newOutputStream(entry.staged,
                         StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                    MessageDigest digest = sha256();
                    byte[] buffer = new byte[64 * 1024];
                    long count = 0;
                    for (int n; (n = input.read(buffer)) != -1; ) {
                        count += n;
                        if (count > entry.size) throw new IOException("Bundled DLC size mismatch: " + entry.path);
                        output.write(buffer, 0, n);
                        digest.update(buffer, 0, n);
                    }
                    if (count != entry.size || !hex(digest.digest()).equals(entry.sha256))
                        throw new IOException("Bundled DLC checksum mismatch: " + entry.path);
                }
            }

            // No package becomes visible to ContentManager before all its verified payload files.
            missing.sort(Comparator.comparing(entry -> entry.header));
            for (Entry entry : missing) {
                checkParents(root, entry.target.getParent(), true, createdDirectories);
                // A concurrent install/file change never grants permission to replace anything.
                if (Files.exists(entry.target, NOFOLLOW)) {
                    if (!matches(entry.target, entry))
                        throw new IOException("DLC destination changed during installation: " + entry.path);
                    continue;
                }
                publisher.move(entry.staged, entry.target); // No REPLACE_EXISTING.
                published.add(entry);
            }
            return new Result(true, published.size());
        } catch (IOException | RuntimeException failure) {
            // In particular, undo new headers if an I/O failure interrupts the activation phase.
            // Existing content is never on this list, and a changed new file is kept as well.
            for (int i = published.size() - 1; i >= 0; i--) {
                Entry entry = published.get(i);
                try {
                    if (matches(entry.target, entry)) Files.deleteIfExists(entry.target);
                } catch (IOException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
            }
            for (int i = createdDirectories.size() - 1; i >= 0; i--) {
                try { Files.deleteIfExists(createdDirectories.get(i)); }
                catch (IOException occupiedOrUnavailable) { /* Never recursively remove user content. */ }
            }
            throw failure;
        } finally {
            // Stage has only our numbered files. No recursion into existing user directories.
            for (Entry entry : missing) {
                if (entry.staged != null) {
                    try { Files.deleteIfExists(entry.staged); } catch (IOException ignored) {}
                }
            }
            try { Files.deleteIfExists(stage); } catch (IOException ignored) {}
        }
    }

    private static List<Entry> parseManifest(byte[] bytes) throws IOException {
        try {
            JSONObject manifest = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            Object format = manifest.get("format");
            if (!(format instanceof Integer || format instanceof Long) || ((Number) format).longValue() != 1)
                throw new IOException("Unsupported bundled DLC manifest");
            JSONArray files = manifest.getJSONArray("files");
            if (files.length() == 0 || files.length() > MAX_FILES)
                throw new IOException("Invalid bundled DLC file count");
            List<Entry> entries = new ArrayList<>();
            Set<String> paths = new HashSet<>();
            Set<String> selectedPacks = new HashSet<>();
            long total = 0;
            for (int i = 0; i < files.length(); i++) {
                JSONObject file = files.getJSONObject(i);
                String path = file.getString("path");
                String hash = file.getString("sha256");
                Object sizeValue = file.get("size");
                if (!(sizeValue instanceof Integer || sizeValue instanceof Long))
                    throw new IOException("Invalid bundled DLC file size");
                long size = ((Number) sizeValue).longValue();
                Entry entry = permittedEntry(path, size, hash);
                if (!paths.add(path)) throw new IOException("Duplicate bundled DLC path");
                total += size;
                if (total > MAX_BYTES) throw new IOException("Bundled DLC exceeds size limit");
                entries.add(entry);
                selectedPacks.add(entry.pack);
            }
            // An incomplete bundle cannot install a package header and expose missing models.
            for (String pack : selectedPacks) {
                if (!paths.containsAll(packagePaths(pack)))
                    throw new IOException("Incomplete bundled DLC package: " + pack);
            }
            return entries;
        } catch (JSONException badManifest) {
            throw new IOException("Invalid bundled DLC manifest", badManifest);
        }
    }

    private static Entry permittedEntry(String path, long size, String hash) throws IOException {
        if (size <= 0 || size > MAX_BYTES || !hash.matches("[0-9a-f]{64}"))
            throw new IOException("Invalid bundled DLC size/checksum");
        for (String pack : PACKS.keySet()) {
            if (packagePaths(pack).contains(path)) {
                boolean header = path.startsWith(BASE + "Headers/");
                if (header && size != 0x148 && size != 0x14c)
                    throw new IOException("Invalid bundled DLC runtime header size");
                return new Entry(path, size, hash, pack, header);
            }
        }
        throw new IOException("Unexpected bundled DLC path");
    }

    private static Set<String> packagePaths(String pack) {
        String prefix = BASE + "00000002/" + pack + "/";
        String id = PACKS.get(pack);
        Set<String> paths = new HashSet<>(Arrays.asList(
            prefix + "identifier", prefix + "filelist_p" + id + "img_e.x360.bin",
            prefix + "filelist_p" + id + "scr_e.x360.bin", prefix + "white_p" + id + "img_e.x360.bin",
            prefix + "white_p" + id + "scr_e.x360.bin",
            BASE + "Headers/00000002/" + pack + ".header"));
        return paths;
    }

    private static void checkParents(Path root, Path parent, boolean create, List<Path> created) throws IOException {
        Path current = root;
        if (Files.isSymbolicLink(root) || !Files.isDirectory(root, NOFOLLOW))
            throw new IOException("DLC user root changed during installation");
        for (Path component : root.relativize(parent)) {
            current = current.resolve(component);
            if (!Files.exists(current, NOFOLLOW)) {
                if (!create) continue;
                Files.createDirectory(current);
                created.add(current);
            }
            if (Files.exists(current, NOFOLLOW)
                    && (Files.isSymbolicLink(current) || !Files.isDirectory(current, NOFOLLOW)))
                throw new IOException("DLC destination contains a link or non-directory");
        }
    }

    private static boolean matches(Path path, Entry entry) throws IOException {
        if (!Files.isRegularFile(path, NOFOLLOW) || Files.isSymbolicLink(path) || Files.size(path) != entry.size)
            return false;
        MessageDigest digest = sha256();
        try (InputStream input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            byte[] buffer = new byte[64 * 1024];
            for (int n; (n = input.read(buffer)) != -1; ) digest.update(buffer, 0, n);
        }
        return hex(digest.digest()).equals(entry.sha256);
    }

    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) result.append(String.format(java.util.Locale.ROOT, "%02x", value & 0xff));
        return result.toString();
    }

    private static byte[] readBounded(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        for (int n; (n = input.read(buffer)) != -1; ) {
            if (output.size() + n > limit) throw new IOException("Bundled DLC manifest is too large");
            output.write(buffer, 0, n);
        }
        return output.toByteArray();
    }
}
