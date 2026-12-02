package com.lrrecomp.android;

import static org.junit.Assert.*;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Synthetic bytes only: checks private offline seeds and interrupted installs. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ShaderSeedTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();
    private final Map<String, byte[]> assets = new LinkedHashMap<>();
    private File cache;

    @Before public void setup() throws Exception {
        cache = temporary.newFolder("cache");
        put("stamp.txt", "0123456789abcdef 16");
        put("5351081B.psmeta", "synthetic-meta");
        put("5351081B.xsh", "synthetic-shader");
    }
    private void put(String name, String content) {
        assets.put("shader_seed/" + name, content.getBytes(StandardCharsets.US_ASCII));
    }
    private File file(String name) { return new File(cache, "shaders/shareable/" + name); }
    private boolean install(boolean xpso) throws IOException {
        return ShaderSeed.install(path -> {
            byte[] bytes = assets.get(path);
            if (bytes == null) throw new FileNotFoundException(path);
            return new ByteArrayInputStream(bytes);
        }, cache, xpso);
    }

    @Test public void offlineSeedNeedsNoRuntimePipelineDescriptions() throws Exception {
        assertTrue(install(false));
        assertEquals(16, file("5351081B.xsh").length());
        assertTrue(file("5351081B.psmeta").isFile());
        assertFalse(file("5351081B.fbo.vk.xpso").exists());
        assertFalse(install(false));
    }
    @Test public void existingFullSeedStillCopiesRuntimeDescriptions() throws Exception {
        put("5351081B.fbo.vk.xpso", "synthetic-pipelines");
        assertTrue(install(true));
        assertTrue(file("5351081B.fbo.vk.xpso").isFile());
    }
    @Test public void missingRequiredMetadataLeavesOldShaderAndRetries() throws Exception {
        file("5351081B.xsh").getParentFile().mkdirs();
        Files.write(file("5351081B.xsh").toPath(), new byte[] { 1, 2 });
        byte[] meta = assets.remove("shader_seed/5351081B.psmeta");
        try { install(false); fail("metadata failure must not count as success"); }
        catch (IOException expected) { }
        assertEquals(2, file("5351081B.xsh").length());
        assertFalse(file("shader_seed.stamp").exists());
        assets.put("shader_seed/5351081B.psmeta", meta);
        assertTrue(install(false));
    }
    @Test public void truncatedShaderIsNotPublishedOrStamped() throws Exception {
        put("5351081B.xsh", "truncated");
        try { install(false); fail("size mismatch must fail"); }
        catch (IOException expected) { }
        assertFalse(file("5351081B.xsh").exists());
        assertFalse(file("5351081B.xsh.seed").exists());
        assertFalse(file("shader_seed.stamp").exists());
    }
    @Test public void largerPlayerCacheIsKept() throws Exception {
        file("5351081B.xsh").getParentFile().mkdirs();
        byte[] player = new byte[32];
        Files.write(file("5351081B.xsh").toPath(), player);
        assertFalse(install(false));
        assertArrayEquals(player, Files.readAllBytes(file("5351081B.xsh").toPath()));
    }
    @Test public void newSeedBootstrapsEvenWithExistingPipelineDescriptions() throws Exception {
        file("5351081B.fbo.vk.xpso").getParentFile().mkdirs();
        Files.write(file("5351081B.fbo.vk.xpso").toPath(), new byte[80]);
        assertTrue(ShaderSeed.needsSynchronousBootstrap(cache, true));
    }
    @Test public void missingPipelineDescriptionsBootstrapWithoutChangingCache() throws Exception {
        assertTrue(ShaderSeed.needsSynchronousBootstrap(cache, false));
        assertFalse(file("5351081B.fbo.vk.xpso").exists());
    }
    @Test public void emptyTruncatedAndHeaderOnlyDescriptionsBootstrap() throws Exception {
        file("5351081B.fbo.vk.xpso").getParentFile().mkdirs();
        for (int bytes : new int[] {0, 8, 12}) {
            Files.write(file("5351081B.fbo.vk.xpso").toPath(), new byte[bytes]);
            assertTrue("pipeline description bytes=" + bytes,
                ShaderSeed.needsSynchronousBootstrap(cache, false));
        }
    }
    @Test public void populatedOwnCacheReturnsToNormalAsyncOnLaterLaunch() throws Exception {
        file("5351081B.fbo.vk.xpso").getParentFile().mkdirs();
        byte[] ownCache = new byte[80]; // 12-byte header + one 68-byte stored description.
        Files.write(file("5351081B.fbo.vk.xpso").toPath(), ownCache);
        assertFalse(ShaderSeed.needsSynchronousBootstrap(cache, false));
        assertArrayEquals(ownCache, Files.readAllBytes(file("5351081B.fbo.vk.xpso").toPath()));
    }
}
