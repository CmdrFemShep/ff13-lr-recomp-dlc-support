package com.lrrecomp.android;

import static org.junit.Assert.*;

import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Only synthetic byte strings; no original game data or ownership records. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class OwnedDlcInstallerTest {
    private static final String PACK = "25094DC649BFF935AE16038B471CF29766C6685C53";
    private static final String PREFIX = OwnedDlcInstaller.BASE + "00000002/" + PACK + "/";
    private static final String HEADER = OwnedDlcInstaller.BASE + "Headers/00000002/" + PACK + ".header";
    private Path root;
    private Map<String, byte[]> assets;

    @Before public void setup() throws Exception {
        root = Files.createTempDirectory("owned-dlc-test").resolve("user");
        assets = new LinkedHashMap<>();
    }

    private OwnedDlcInstaller.Result install() throws IOException {
        return OwnedDlcInstaller.install(path -> {
            byte[] bytes = assets.get(path);
            if (bytes == null) throw new FileNotFoundException(path);
            return new ByteArrayInputStream(bytes);
        }, root.toFile(), Files::move);
    }

    private void fixture() throws Exception {
        fixturePackage(PACK, "0000001");
    }

    private void fixturePackage(String pack, String id) throws Exception {
        String prefix = OwnedDlcInstaller.BASE + "00000002/" + pack + "/";
        String[] names = { "identifier", "filelist_p" + id + "img_e.x360.bin", "filelist_p" + id + "scr_e.x360.bin",
                           "white_p" + id + "img_e.x360.bin", "white_p" + id + "scr_e.x360.bin" };
        for (String name : names)
            assets.put(OwnedDlcInstaller.ASSET_DIR + prefix + name, ("synthetic-" + name).getBytes(StandardCharsets.UTF_8));
        assets.put(OwnedDlcInstaller.ASSET_DIR + OwnedDlcInstaller.BASE + "Headers/00000002/" + pack + ".header", new byte[0x14c]);
        manifest();
    }

    private void manifest() throws Exception {
        JSONArray files = new JSONArray();
        for (Map.Entry<String, byte[]> asset : assets.entrySet()) {
            if (asset.getKey().endsWith("manifest.json")) continue;
            files.put(new JSONObject().put("path", asset.getKey().substring(OwnedDlcInstaller.ASSET_DIR.length()))
                .put("size", asset.getValue().length).put("sha256", hash(asset.getValue())));
        }
        assets.put(OwnedDlcInstaller.ASSET_DIR + "manifest.json",
            new JSONObject().put("format", 1).put("files", files).toString().getBytes(StandardCharsets.UTF_8));
    }

    private JSONObject json() throws Exception {
        return new JSONObject(new String(assets.get(OwnedDlcInstaller.ASSET_DIR + "manifest.json"), StandardCharsets.UTF_8));
    }

    private void replaceManifest(JSONObject json) {
        assets.put(OwnedDlcInstaller.ASSET_DIR + "manifest.json", json.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static String hash(byte[] bytes) throws Exception {
        StringBuilder hash = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(bytes)) hash.append(String.format("%02x", b & 255));
        return hash.toString();
    }

    private void assertRejected() throws Exception {
        try { install(); fail("Invalid bundle accepted"); }
        catch (IOException expected) {}
    }

    @Test public void noBundledAssetsIsANoopWithoutCreatingUserRoot() throws Exception {
        assertFalse(install().bundled);
        assertFalse(Files.exists(root));
    }

    @Test public void completePackageInstallsThenRechecksIdempotently() throws Exception {
        fixture();
        assertEquals(6, install().installedFiles);
        assertEquals(0, install().installedFiles);
        assertArrayEquals(assets.get(OwnedDlcInstaller.ASSET_DIR + PREFIX + "identifier"),
            Files.readAllBytes(root.resolve(PREFIX + "identifier")));
        assertTrue(Files.isRegularFile(root.resolve(HEADER)));
        try (java.util.stream.Stream<Path> children = Files.list(root)) {
            assertEquals(1, children.count()); // Temporary staging directories are gone.
        }
    }

    @Test public void corruptLateAssetPublishesNothingIncludingHeaders() throws Exception {
        fixture();
        assets.put(OwnedDlcInstaller.ASSET_DIR + HEADER, new byte[0x148]); // Size differs from manifest.
        assertRejected();
        assertFalse(Files.exists(root.resolve(PREFIX + "identifier")));
        assertFalse(Files.exists(root.resolve(HEADER)));
        try (java.util.stream.Stream<Path> children = Files.list(root)) { assertEquals(0, children.count()); }
    }

    @Test public void sameSizeChecksumFailurePublishesNothing() throws Exception {
        fixture();
        assets.get(OwnedDlcInstaller.ASSET_DIR + HEADER)[0] = 42;
        assertRejected();
        assertFalse(Files.exists(root.resolve(HEADER)));
        assertFalse(Files.exists(root.resolve(PREFIX)));
    }

    @Test public void differentExistingContentIsNotOverwritten() throws Exception {
        fixture();
        Path existing = root.resolve(PREFIX + "identifier");
        Files.createDirectories(existing.getParent());
        byte[] previous = "keep-existing-content".getBytes(StandardCharsets.UTF_8);
        Files.write(existing, previous);
        assertRejected();
        assertArrayEquals(previous, Files.readAllBytes(existing));
        assertFalse(Files.exists(root.resolve(HEADER)));
    }

    @Test public void incompletePackageCannotActivateItsHeader() throws Exception {
        fixture();
        assets.remove(OwnedDlcInstaller.ASSET_DIR + PREFIX + "identifier");
        manifest();
        assertRejected();
        assertFalse(Files.exists(root));
    }

    @Test public void traversalAndUnknownRuntimePathsAreRejected() throws Exception {
        fixture();
        JSONObject json = json();
        json.getJSONArray("files").getJSONObject(0).put("path", "../savedata/escape");
        replaceManifest(json);
        assertRejected();
        assertFalse(Files.exists(root));
        json.getJSONArray("files").getJSONObject(0).put("path", OwnedDlcInstaller.BASE + "00000001/save.dat");
        replaceManifest(json);
        assertRejected();
        assertFalse(Files.exists(root));
    }

    @Test public void duplicatePathAndOversizedMetadataAreRejected() throws Exception {
        fixture();
        JSONObject json = json();
        json.getJSONArray("files").put(json.getJSONArray("files").getJSONObject(0));
        replaceManifest(json);
        assertRejected();
        fixture();
        json = json();
        json.getJSONArray("files").getJSONObject(0).put("size", 201L * 1024 * 1024);
        replaceManifest(json);
        assertRejected();
        assertFalse(Files.exists(root));
    }

    @Test public void symlinkedDestinationCannotWriteOutsideUserRoot() throws Exception {
        fixture();
        Files.createDirectories(root);
        Path outside = Files.createTempDirectory("owned-dlc-outside");
        try { Files.createSymbolicLink(root.resolve("0000000000000000"), outside); }
        catch (UnsupportedOperationException | java.nio.file.FileSystemException unavailable) {
            org.junit.Assume.assumeNoException("Host cannot create symlinks", unavailable);
        }
        assertRejected();
        try (java.util.stream.Stream<Path> children = Files.list(outside)) { assertEquals(0, children.count()); }
    }

    @Test public void failedHeaderPublishRollsBackOnlyNewFiles() throws Exception {
        fixture();
        Path existing = root.resolve(PREFIX + "identifier");
        Files.createDirectories(existing.getParent());
        byte[] original = assets.get(OwnedDlcInstaller.ASSET_DIR + PREFIX + "identifier");
        Files.write(existing, original);
        try {
            OwnedDlcInstaller.install(path -> new ByteArrayInputStream(assets.get(path)), root.toFile(), (source, target) -> {
                if (target.toString().endsWith(".header")) throw new IOException("Synthetic activation failure");
                Files.move(source, target);
            });
            fail("Synthetic publish failure ignored");
        } catch (IOException expected) {}
        assertArrayEquals(original, Files.readAllBytes(existing));
        assertFalse(Files.exists(root.resolve(HEADER)));
        try (java.util.stream.Stream<Path> files = Files.list(existing.getParent())) { assertEquals(1, files.count()); }
    }

    @Test public void secondHeaderFailureAlsoRollsBackFirstActivation() throws Exception {
        fixture();
        fixturePackage("70B94D3CD7C5CD4A546902087356F279C9DE7B5C53", "0000002");
        int[] activated = { 0 };
        try {
            OwnedDlcInstaller.install(path -> new ByteArrayInputStream(assets.get(path)), root.toFile(), (source, target) -> {
                if (target.toString().endsWith(".header") && ++activated[0] == 2)
                    throw new IOException("Synthetic second activation failure");
                Files.move(source, target);
            });
            fail("Synthetic publish failure ignored");
        } catch (IOException expected) {}
        assertEquals(2, activated[0]);
        try (java.util.stream.Stream<Path> files = Files.walk(root)) {
            assertEquals(0, files.filter(Files::isRegularFile).count());
        }
    }

    @Test public void builderSuppliedBundleIsVerifiedLocallyWhenRequested() throws Exception {
        String localBundle = System.getenv("LR_OWNED_DLC_TEST_ROOT");
        org.junit.Assume.assumeTrue("Optional local owner-supplied bundle", localBundle != null && !localBundle.isEmpty());
        Path bundle = new java.io.File(localBundle).toPath();
        OwnedDlcInstaller.Assets source = asset -> Files.newInputStream(bundle.resolve(asset.substring(OwnedDlcInstaller.ASSET_DIR.length())));
        assertEquals(54, OwnedDlcInstaller.install(source, root.toFile(), Files::move).installedFiles);
        assertEquals(0, OwnedDlcInstaller.install(source, root.toFile(), Files::move).installedFiles);
    }
}
